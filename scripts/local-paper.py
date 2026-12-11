"""Run the single-operator paper workspace on loopback with repo-local toolchains."""
import argparse
import base64
import fcntl
import json
import os
from pathlib import Path
import secrets
import signal
import shutil
import socket
import subprocess
import sys
import time
import tempfile
from urllib.request import urlopen


ROOT = Path(__file__).resolve().parents[1]
STATE = ROOT / ".local-paper"
TMP = ROOT / ".tmp"
TOOLS = TMP / "tools"
PORTS = {"postgres": 45432, "redis": 46379, "api": 48080, "ui": 4173}


def one(pattern):
    paths = list(ROOT.glob(pattern))
    if len(paths) != 1 or not paths[0].is_file():
        raise RuntimeError(f"Expected one {pattern} inside this checkout. See docs/LOCAL.md")
    return paths[0]


def wait_for(process, name, check):
    for _ in range(240):
        if process.poll() is not None:
            raise RuntimeError(f"{name} exited. See .tmp/local-paper-logs/{name}.log")
        try:
            if check():
                return
        except OSError:
            pass
        time.sleep(.25)
    raise RuntimeError(f"{name} did not become ready within 60 seconds")


def http_ready(port, path):
    with urlopen(f"http://127.0.0.1:{port}{path}", timeout=1) as response:
        return response.status == 200


def run(args):
    os.umask(0o077)
    STATE.mkdir(exist_ok=True)
    with (STATE / "run.lock").open("a") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            raise RuntimeError("The local paper workspace is already running")
        (STATE / "stop-request").unlink(missing_ok=True)
        TMP.mkdir(exist_ok=True)
        with tempfile.TemporaryDirectory(prefix="paper-release-", dir=TMP) as release:
            start(args, Path(release))


def request_stop():
    lock_file = STATE / "run.lock"
    if not lock_file.exists():
        raise RuntimeError("No running local paper workspace")
    with lock_file.open("r") as lock:
        try:
            fcntl.flock(lock, fcntl.LOCK_EX | fcntl.LOCK_NB)
        except BlockingIOError:
            (STATE / "stop-request").touch()
            print("Stopping the local paper workspace.")
            return
    raise RuntimeError("No running local paper workspace")


def set_entries(allowed):
    # Use the driver already installed for the repo's ingestion and research tests.
    sys.path.insert(0, str(TMP / "pylib"))
    import psycopg2
    config = json.loads((STATE / "server.json").read_text())
    with psycopg2.connect(host="127.0.0.1", port=PORTS["postgres"], dbname="postgres", user="qe_local",
                          password=config["postgres"], connect_timeout=3) as connection:
        with connection.cursor() as cursor:
            cursor.execute("UPDATE paper_entry_control SET allow_entries = %s WHERE id = 1", (allowed,))
            if cursor.rowcount != 1:
                raise RuntimeError("Missing the paper entry control row")
    print("New paper entries allowed." if allowed else "New paper entries paused. Open-position monitoring continues.")


def start(args, release):
    pg = one(".tmp/tools/pg/bin/postgres").parent
    redis = one(".tmp/tools/redis-*/src/redis-server")
    java = one(".tmp/tools/jdk/Contents/Home/bin/java")
    node = one(".tmp/tools/node-*/bin/node")
    vite = one("frontend/node_modules/vite/bin/vite.js")
    jar = release / "application.jar"
    shutil.copyfile(one("QuantPlatformApplication/target/*.jar"), jar)
    dist = release / "dist"
    shutil.copytree(one("frontend/dist/index.html").parent, dist)
    for port in PORTS.values():
        with socket.socket() as probe:
            try:
                probe.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
                probe.bind(("127.0.0.1", port))
                probe.listen(1)
            except OSError:
                raise RuntimeError(f"Loopback port {port} is in use")
    logs = TMP / "local-paper-logs"
    for path in (logs, TMP / "tmp", TMP / "home"):
        path.mkdir(parents=True, exist_ok=True)
    private = STATE / "server.json"
    cluster = STATE / "postgres"
    if not private.exists():
        if cluster.exists():
            raise RuntimeError("Restore .local-paper/server.json for the existing paper database")
        config = {key: base64.b64encode(secrets.token_bytes(32)).decode()
                  for key in ("postgres", "jwt", "encryption")}
        with private.open("x") as target:
            json.dump(config, target)
    config = json.loads(private.read_text())
    env = {"HOME": str(TMP / "home"), "TMPDIR": str(TMP / "tmp"), "LC_ALL": "C",
           "PATH": f"{node.parent}:/usr/bin:/bin:/usr/sbin:/sbin"}
    if not (cluster / "PG_VERSION").exists():
        command = [pg / "initdb", "-D", cluster, "-U", "qe_local", "--encoding=UTF8",
                   "--locale=C", "--auth=scram-sha-256"]
        with tempfile.NamedTemporaryFile(dir=TMP / "tmp") as pw, (logs / "initdb.log").open("ab") as log:
            pw.write((config["postgres"] + "\n").encode())
            pw.flush()
            subprocess.run([*command, "--pwfile=" + pw.name], cwd=ROOT, env=env,
                           stdout=log, stderr=subprocess.STDOUT, check=True)
    account_settings = {"QUANTEDGE_DELTAACCOUNT_ENABLED": "false"}
    if args.delta_testnet:
        viewer_key = STATE / "account-viewer-key"
        if not viewer_key.exists():
            with viewer_key.open("x") as target:
                target.write(base64.b64encode(secrets.token_bytes(32)).decode())
        account_settings = {"QUANTEDGE_DELTAACCOUNT_ENABLED": "true", "QUANTEDGE_DELTAACCOUNT_ENVIRONMENT": "testnet",
                            "QUANTEDGE_DELTAACCOUNT_ENCRYPTIONKEY": viewer_key.read_text()}
    processes = []

    def launch(name, command, extra=None, cwd=ROOT):
        with (logs / (name + ".log")).open("wb") as log:
            proc = subprocess.Popen(command, cwd=cwd, env={**env, **(extra or {})}, stdin=subprocess.DEVNULL,
                                    stdout=log, stderr=subprocess.STDOUT, start_new_session=True)
        processes.append((name, proc))
        return proc

    def stop(signum, frame):
        raise KeyboardInterrupt

    signal.signal(signal.SIGTERM, stop)
    try:
        db = launch("postgres", [pg / "postgres", "-D", cluster, "-h", "127.0.0.1", "-p", str(PORTS["postgres"]),
                                 "-k", STATE, "-c", "shared_buffers=32MB", "-c", "max_connections=30"])
        def postgres_ready():
            pidfile = cluster / "postmaster.pid"
            lines = pidfile.read_text().splitlines()
            return len(lines) >= 8 and lines[0] == str(db.pid) and lines[7].strip() == "ready"
        wait_for(db, "postgres", postgres_ready)
        cache = launch("redis", [redis, "--bind", "127.0.0.1", "--port", str(PORTS["redis"]), "--protected-mode", "yes",
                                 "--dir", STATE, "--save", "", "--appendonly", "no", "--maxmemory", "64mb"])
        def redis_ready():
            with socket.create_connection(("127.0.0.1", PORTS["redis"]), timeout=1) as stream:
                stream.sendall(b"PING\r\n")
                return stream.recv(32).startswith(b"+PONG")
        wait_for(cache, "redis", redis_ready)
        api = launch("api", [java, "-Xms96m", "-Xmx384m", "-XX:ActiveProcessorCount=2", "-XX:-UsePerfData",
                             f"-Duser.home={env['HOME']}", f"-Djava.io.tmpdir={env['TMPDIR']}", "-jar", jar], {
            "SERVER_ADDRESS": "127.0.0.1", "SERVER_PORT": str(PORTS["api"]), "JWT_SECRET": config["jwt"],
            "ENCRYPTION_KEY": config["encryption"], "DB_PASS": config["postgres"],
            "SPRING_CONFIG_LOCATION": "classpath:/application.yml", "SPRING_DATASOURCE_USERNAME": "qe_local",
            "SPRING_DATASOURCE_URL": f"jdbc:postgresql://127.0.0.1:{PORTS['postgres']}/postgres",
            "SPRING_DATASOURCE_HIKARI_MAXIMUMPOOLSIZE": "6", "SPRING_DATASOURCE_HIKARI_MINIMUMIDLE": "1",
            "SPRING_DATA_REDIS_HOST": "127.0.0.1", "SPRING_DATA_REDIS_PORT": str(PORTS["redis"]),
            "QUANTEDGE_SCHEDULING_ENABLED": str(args.research_paper).lower(), "QUANTEDGE_META_RETRAIN_CRON": "-",
            "QUANTEDGE_PAPER_QUOTES_ENABLED": "true", "QUANTEDGE_PAPER_LOCALOPERATOR": "true", "QUANTEDGE_LIVEEXECUTION_ENABLED": "false", **account_settings,
        })
        wait_for(api, "api", lambda: http_ready(PORTS["api"], "/actuator/health"))
        ui = launch("ui", [node, vite, "preview", "--outDir", str(dist), "--host", "127.0.0.1", "--port", str(PORTS["ui"]), "--strictPort"],
                    {"VITE_BACKEND_URL": f"http://127.0.0.1:{PORTS['api']}", "QUANTEDGE_LOCAL_PAPER": "true"},
                    ROOT / "frontend")
        wait_for(ui, "ui", lambda: http_ready(PORTS["ui"], "/actuator/health"))
        mode = "experimental paper scheduler enabled" if args.research_paper else "on-demand research"
        print(f"QuantEdge ready at http://127.0.0.1:{PORTS['ui']} ({mode}). Ctrl+C to stop.", flush=True)
        while all(proc.poll() is None for _, proc in processes):
            if (STATE / "stop-request").exists():
                return
            time.sleep(1)
        raise RuntimeError("A workspace process exited. Check .tmp/local-paper-logs")
    finally:
        for name, proc in reversed(processes):
            if proc.poll() is None:
                proc.send_signal(signal.SIGINT if name == "postgres" else signal.SIGTERM)
                try:
                    proc.wait(timeout=15)
                except subprocess.TimeoutExpired:
                    # Leave a slow database shutdown to PostgreSQL so committed data stays intact.
                    if name != "postgres":
                        proc.kill()
                        proc.wait()


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--research-paper", action="store_true", help="run experimental paper strategies with public Binance bars")
    parser.add_argument("--delta-testnet", action="store_true", help="enable the read-only Delta India testnet account viewer")
    try:
        control = parser.add_mutually_exclusive_group()
        control.add_argument("--stop", action="store_true", help="stop the repo-local workspace and retain its ledger")
        control.add_argument("--pause-entries", action="store_true", help="pause new paper entries in the running local database")
        control.add_argument("--resume-entries", action="store_true", help="resume new paper entries in the running local database")
        args = parser.parse_args()
        if args.stop:
            request_stop()
        elif args.pause_entries or args.resume_entries:
            set_entries(args.resume_entries)
        else:
            run(args)
    except KeyboardInterrupt:
        pass
    except (OSError, RuntimeError, subprocess.SubprocessError) as error:
        sys.exit(str(error))
