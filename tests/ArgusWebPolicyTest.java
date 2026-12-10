package com.pantheon.personal;
public final class ArgusWebPolicyTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        check(ArgusWebPolicy.allowed("https://x.com/i/flow/login"));
        check(!ArgusWebPolicy.allowed("https://x.com.evil.test/"));
        check(!ArgusWebPolicy.allowed("https://x.com@evil.test/"));
        check(!ArgusWebPolicy.allowed("http://x.com/"));
        check(!ArgusWebPolicy.allowed("https://x.com:8443/"));
        check(!ArgusWebPolicy.canRead("https://x.com/messages"));
        check(!ArgusWebPolicy.canRead("https://x.com/i/flow/login"));
        check(ArgusWebPolicy.canRead("https://x.com/search?q=AI&f=live"));
        check(ArgusWebPolicy.canRead("https://x.com/OpenAI"));
        check(ArgusWebPolicy.canRead("https://x.com/OpenAI/status/123"));
        System.out.println("ARGUS Web policy PASS");
    }
}
