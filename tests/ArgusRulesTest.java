package com.pantheon.personal;
public final class ArgusRulesTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args){
        check(ArgusRules.postId("https://x.com/OpenAI/status/123?s=20").equals("123"));
        check(ArgusRules.postId("https://twitter.com/i/web/status/999").equals("999"));
        check(ArgusRules.postId("https://example.org/x.com/a/status/123").isEmpty());
        check(ArgusRules.parse(" AI \n@OpenAI\nAI\n\n").size()==2);
        check(ArgusRules.matches("@OpenAI","投稿 @openai: update"));
        check(!ArgusRules.matches("@OpenAI","@OpenAI_news"));
        check(ArgusRules.matches("ゼロデイ","新規ゼロデイ"));
        check(!ArgusRules.any(java.util.Collections.emptyList(),"anything"));
        System.out.println("ARGUS rules PASS");
    }
}
