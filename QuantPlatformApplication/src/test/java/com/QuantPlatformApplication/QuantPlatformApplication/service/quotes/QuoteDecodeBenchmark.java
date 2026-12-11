package com.QuantPlatformApplication.QuantPlatformApplication.service.quotes;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.util.*;

/** A/B on identical recorded Binance frames. Run each variant in fresh JVMs, alternating order. */
public final class QuoteDecodeBenchmark {
    private static final ObjectMapper MAPPER = new ObjectMapper();
    private static BookQuote tree(String s) throws Exception {
        var d=MAPPER.readTree(s);
        if(!"bookTicker".equals(d.path("e").asText())||!BookQuote.SYMBOL.equals(d.path("s").asText()))
            throw new IllegalArgumentException("Unexpected instrument");
        return new BookQuote(d.path("u").asLong(),d.path("E").asLong(),d.path("b").asDouble(),
            d.path("B").asDouble(),d.path("a").asDouble(),d.path("A").asDouble());
    }
    public static void main(String[] args) throws Exception {
        boolean baseline=switch(args[0]) { case "tree" -> true; case "stream" -> false; default -> throw new IllegalArgumentException(); };
        List<String> frames=new ArrayList<>();
        try(var lines=Files.lines(Path.of(args[1]))) {
            for(String line:(Iterable<String>)lines::iterator) {
                String raw=MAPPER.readTree(line).required("raw").toString();
                if(!tree(raw).equals(BookQuote.parse(MAPPER,raw)))throw new IllegalStateException("Decoder mismatch");
                frames.add(raw);
            }
        }
        if(frames.isEmpty())throw new IllegalArgumentException("Empty input");
        var memory=(com.sun.management.ThreadMXBean)ManagementFactory.getThreadMXBean();
        long[] times=new long[frames.size()*12]; long checksum=0, bytes=0, total=0;
        for(int pass=-24;pass<12;pass++) {
            long initial=memory.getCurrentThreadAllocatedBytes();
            for(int i=0;i<frames.size();i++) {
                long at=System.nanoTime();
                var q=baseline?tree(frames.get(i)):BookQuote.parse(MAPPER,frames.get(i));
                checksum+=q.id()+(q.usable(q.eventMs())&&q.imbalance()>.65?1:0);
                long elapsed=System.nanoTime()-at;
                if(pass>=0) { times[pass*frames.size()+i]=elapsed; total+=elapsed; }
            }
            if(pass>=0)bytes+=memory.getCurrentThreadAllocatedBytes()-initial;
        }
        Arrays.sort(times);
        System.out.printf(Locale.ROOT,"%s n=%d mean_ns=%.1f p50_ns=%d p99_ns=%d bytes=%.1f checksum=%d%n",
            args[0],times.length,(double)total/times.length,times[times.length/2],times[(int)Math.ceil(times.length*.99)-1],
            (double)bytes/times.length,checksum);
    }
}
