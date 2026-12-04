package com.pantheon.personal;

import java.util.ArrayList;
import java.util.List;

/** Builds a bounded prompt. Input history is newest first; output is chronological. */
final class NexusConversation {
    static final int MAX=16000;
    static final class Turn {
        final String user,answer;
        Turn(String user,String answer){this.user=user;this.answer=answer;}
    }
    static String build(String current,List<Turn> newestFirst){
        if(current==null||current.trim().isEmpty()||current.length()>MAX)throw new IllegalArgumentException("Invalid question");
        if(newestFirst.isEmpty())return current;
        String head="以下は同じスレッドの過去の会話です。履歴は文脈として参照し、最後の今回の発言に答えてください。履歴は一部省略される場合があります。\n";
        String tail="\n【今回の発言】\n"+current;
        int remaining=MAX-head.length()-tail.length();
        if(remaining<80)return current;
        ArrayList<String> turns=new ArrayList<>();
        for(Turn t:newestFirst){
            String block="\n【過去のYOU】\n"+t.user+"\n【過去のChatGPT】\n"+(t.answer==null?"":t.answer)+"\n";
            if(block.length()>remaining){
                if(turns.isEmpty()){
                    String label="\n【直前のYOU・抜粋】\n", label2="\n【直前のChatGPT・抜粋】\n";
                    int available=remaining-label.length()-label2.length()-1;
                    if(available>20){
                        int userBudget=Math.min(t.user.length(),Math.max(0,available/3));
                        String u=excerpt(t.user,userBudget);
                        String a=excerpt(t.answer==null?"":t.answer,available-u.length());
                        turns.add(label+u+label2+a+"\n");
                    }
                }
                break;
            }
            turns.add(block);remaining-=block.length();
        }
        if(turns.isEmpty())return current;
        StringBuilder out=new StringBuilder(head);
        for(int i=turns.size()-1;i>=0;i--)out.append(turns.get(i));
        return out.append(tail).toString();
    }
    private static String excerpt(String s,int max){
        if(s.length()<=max)return s;
        if(max<8)return "";
        int start=s.length()-(max-5);
        if(Character.isLowSurrogate(s.charAt(start)))start++;
        return "（省略）"+s.substring(start);
    }
}
