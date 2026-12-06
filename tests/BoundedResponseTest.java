package com.pantheon.personal;

import java.io.*;
import java.nio.charset.StandardCharsets;

final class BoundedResponseTest {
    private static final class Tracked extends ByteArrayInputStream {
        boolean closed;
        Tracked(byte[] data) { super(data); }
        @Override public void close() { closed=true; }
    }
    private static void check(boolean value) { if(!value)throw new AssertionError(); }
    public static void main(String[] args)throws Exception {
        byte[] utf="日本語".getBytes(StandardCharsets.UTF_8);
        Tracked exact=new Tracked(utf);
        check("日本語".equals(BoundedResponse.readText(exact,utf.length,"empty","large")));
        check(exact.closed);
        Tracked oversized=new Tracked(new byte[8193]);
        try {
            BoundedResponse.readText(oversized,8192,"empty","large");
            throw new AssertionError("oversize accepted");
        } catch(IOException expected) {
            check("large".equals(expected.getMessage()));
            check(oversized.closed);
        }
        try {
            BoundedResponse.readText(null,8,"empty","large");
            throw new AssertionError("null accepted");
        } catch(IOException expected) { check("empty".equals(expected.getMessage())); }
        check("".equals(BoundedResponse.readText(new ByteArrayInputStream(new byte[0]),0,"empty","large")));
        System.out.println("BoundedResponse PASS");
    }
}
