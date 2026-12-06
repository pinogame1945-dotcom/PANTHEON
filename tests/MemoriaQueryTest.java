package com.pantheon.personal;
public class MemoriaQueryTest {
    static void check(boolean b){if(!b)throw new AssertionError();}
    static boolean match(String q,String t){return MemoriaQuery.parse(q).matches(MemoriaQuery.normalize(t));}
    public static void main(String[] args){
        check(match("脆弱性 PHP","ＰＨＰの脆弱性"));check(!match("脆弱性 -PHP","ＰＨＰの脆弱性"));
        check(match("ｶﾀｶﾅ","かたかな"));check(match("カフェ","ｶﾌｪ"));
        check(match("\"foo bar\" -baz","FOO BAR"));check(!match("\"foo bar\"","foo x bar"));
        check(match("% _","literal % and _"));check(!match("%","anything"));check(match("","anything"));check(match("-広告","通知"));
        try{MemoriaQuery.parse("\"bad");throw new AssertionError();}catch(IllegalArgumentException expected){}
        String s="x".repeat(1000)+"脆弱性"+"x".repeat(500);check(MemoriaQuery.parse("脆弱性").excerpt(s).contains("脆弱性"));
        System.out.println("MEMORIA query PASS");
    }
}
