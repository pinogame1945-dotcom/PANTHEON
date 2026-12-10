package com.pantheon.personal;
public final class ArgusWebPolicyTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        check(ArgusWebPolicy.allowed("https://x.com/i/flow/login"));
        check(!ArgusWebPolicy.allowed("https://x.com.evil.test/"));
        check(!ArgusWebPolicy.allowed("https://x.com@evil.test/"));
        check(!ArgusWebPolicy.allowed("http://x.com/"));
        check(!ArgusWebPolicy.allowed("https://x.com:8443/"));
        check(ArgusWebPolicy.isHome("https://x.com/home"));
        check(!ArgusWebPolicy.isHome("https://x.com/i/flow/login"));
        check(!ArgusWebPolicy.isHome("https://evil.test/home"));
        check(ArgusWebPolicy.isLogin("https://x.com/i/flow/login"));
        check(!ArgusWebPolicy.isLogin("https://x.com/home"));
        System.out.println("ARGUS login route policy PASS");
    }
}
