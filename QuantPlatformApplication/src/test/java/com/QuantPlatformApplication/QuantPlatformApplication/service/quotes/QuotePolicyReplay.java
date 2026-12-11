package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import java.io.*;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.time.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Offline research entry point. Supply chronological Binance daily BTCUSDT bookTicker ZIP files. */
public final class QuotePolicyReplay {
    private static final BigDecimal TICK = new BigDecimal("0.10"), STEP = new BigDecimal("0.001");
    private static final VenueFilters.Rules RULES = new VenueFilters.Rules(TICK,TICK,new BigDecimal("999999"),STEP,STEP,
        new BigDecimal("120"),new BigDecimal("50"));
    private static final long MINUTE = 60_000;
    private record Outcome(double net, double r) {}
    private static final class Trial {
        final String name;
        final int latency;
        final long holdMs;
        final QuoteSignal pressure;
        final QuoteTrend trend = new QuoteTrend();
        final Deque<Outcome> recent = new ArrayDeque<>();
        double balance=500, peak=500, dailyLoss, qty, requestedQty, plannedR;
        long enteredAt, nextEntry, pendingAt, lastEvent, lastId;
        String exit;
        QuoteRiskPlan plan;
        Trial(String name, double threshold, int latency) {
            this(name,threshold,latency,QuoteRiskPlan.HOLD_MS);
        }
        Trial(String name, double threshold, int latency, long holdMs) {
            this.name=name; this.latency=latency; this.holdMs=holdMs; pressure=new QuoteSignal(threshold);
        }
        void startDay() {
            if (plan != null) throw new IllegalStateException("Unclosed position");
            trend.reset(); pressure.reset(); dailyLoss=0; pendingAt=nextEntry=lastEvent=lastId=0; exit=null;
        }
        double target() {
            int wins=0;
            double net=0, r=0;
            for (Outcome o:recent) { if(o.net>0) wins++; net+=o.net; r+=o.r; }
            return new QuoteEvidence(recent.size(),wins,net,r).targetR();
        }
        double size(QuoteRiskPlan p, BookQuote q) {
            return p.size(RULES,q,balance,0,5,.01,peak*.05-dailyLoss,balance-peak*.85);
        }
        void update(BookQuote q, long start, long stop) {
            long t=q.eventMs();
            if (!q.usable(t) || q.id()<=lastId || t<lastEvent) { pressure.reset(); return; }
            if (lastEvent!=0 && t-lastEvent>500) pressure.reset();
            lastId=q.id(); lastEvent=t; trend.observe(q);
            if (t<start) return;
            if (plan!=null) {
                if (exit==null) {
                    exit=t>=stop ? "END" : QuoteRiskPlan.exitReason(q.bid(),plan.stop(),plan.target(),t-enteredAt,holdMs);
                    if (exit!=null) pendingAt=t+latency;
                } else if (t>=pendingAt && q.bidSize()>=qty) {
                    double price=VenueFilters.fillPrice(q.bid(),TICK,false);
                    double fees=(price+plan.entry())*qty*QuoteLedger.FEE;
                    double net=(price-plan.entry())*qty-fees, r=net/(qty*plan.lossPerUnit());
                    balance+=net; peak=Math.max(balance,peak); dailyLoss+=Math.max(0,-net);
                    if(recent.size()==100)recent.removeFirst();
                    recent.addLast(new Outcome(net,r));
                    System.out.printf(Locale.ROOT,"trade,%s,%d,%s,%.9f,%.9f,%.9f,%.3f%n",name,t,exit,net,r,fees,plan.rewardR());
                    plan=null; exit=null; pendingAt=0; nextEntry=t+30_000; pressure.reset();
                }
                return;
            }
            if (t>=stop) { pendingAt=0; return; }
            if (pendingAt!=0) {
                if (t<pendingAt) return;
                // An unfilled entry expires after the same freshness allowance as a live candidate.
                if (t-pendingAt<=500) {
                    var fill=QuoteRiskPlan.at(q.ask(),TICK,plannedR);
                    if (requestedQty>0 && size(fill,q)>=requestedQty) {
                        plan=fill; enteredAt=t; qty=requestedQty;
                    }
                }
                pendingAt=0;
                return;
            }
            if (t<nextEntry || !trend.rising()) { pressure.reset(); return; }
            if (pressure.evaluate(q)) {
                plannedR=target();
                requestedQty=size(QuoteRiskPlan.at(q.ask(),TICK,plannedR),q);
                if (requestedQty>0) pendingAt=t+latency;
                nextEntry=t+1000;
            }
        }
    }

    public static void main(String[] files) throws Exception {
        if(files.length==0)throw new IllegalArgumentException("Supply BTCUSDT daily bookTicker ZIP files");
        boolean horizonTest = Boolean.getBoolean("quote.holdout");
        var trials=horizonTest ? List.of(new Trial("base",.65,120),new Trial("two_hour",.65,120,120*MINUTE)) : List.of(new Trial("base",.65,120),new Trial("lower",.60,120),new Trial("higher",.70,120),
            new Trial("delay",.65,360));
        double holdingBalance=500;
        for(String file:files) {
            trials.forEach(Trial::startDay);
            String filename=Path.of(file).getFileName().toString();
            LocalDate date=LocalDate.parse(filename.substring(filename.length()-14,filename.length()-4));
            long midnight=date.atStartOfDay().toInstant(ZoneOffset.UTC).toEpochMilli();
            long start=midnight+5*MINUTE, stop=midnight+475*MINUTE, rows=0;
            double holdEntry=0, holdQty=0, holdNet=0;
            boolean holdClosed=false;
            try(var zip=new ZipFile(file); var reader=new BufferedReader(new InputStreamReader(
                    zip.getInputStream(zip.entries().nextElement()),StandardCharsets.US_ASCII))) {
                if(!"update_id,best_bid_price,best_bid_qty,best_ask_price,best_ask_qty,transaction_time,event_time".equals(reader.readLine()))
                    throw new IOException("Unexpected archive columns");
                String line;
                while((line=reader.readLine())!=null) {
                    String[] v=line.split(",");
                    var q=new BookQuote(Long.parseLong(v[0]),Long.parseLong(v[6]),Double.parseDouble(v[1]),
                        Double.parseDouble(v[2]),Double.parseDouble(v[3]),Double.parseDouble(v[4]));
                    if(q.eventMs()>=midnight+480*MINUTE)throw new IOException("Window did not drain before funding boundary");
                    rows++;
                    for(Trial trial:trials)trial.update(q,start,stop);
                    if(holdQty==0 && q.eventMs()>=start+120 && q.usable(q.eventMs())) {
                        holdEntry=VenueFilters.fillPrice(q.ask(),TICK,true);
                        holdQty=RULES.entrySize(holdEntry,q.bid(),Math.min(150,holdingBalance*.25),120,q.askSize());
                    }
                    if(!holdClosed && holdQty>0 && q.eventMs()>=stop+120 && q.bidSize()>=holdQty && q.usable(q.eventMs())) {
                        double price=VenueFilters.fillPrice(q.bid(),TICK,false);
                        holdNet=(price-holdEntry-(price+holdEntry)*QuoteLedger.FEE)*holdQty;
                        holdClosed=true; holdingBalance+=holdNet;
                    }
                    if(holdClosed && trials.stream().allMatch(a->a.plan==null))break;
                }
            }
            if(!holdClosed || trials.stream().anyMatch(a->a.plan!=null))throw new IOException("Incomplete window "+date);
            System.out.printf(Locale.ROOT,"window,%s,%d,%.9f%n",date,rows,holdNet);
        }
    }
}
