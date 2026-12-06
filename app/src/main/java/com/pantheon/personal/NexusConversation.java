package com.pantheon.personal;

import java.util.ArrayList;
import java.util.List;
import java.util.HashSet;
import java.util.Set;

/** Provider-independent transcript and bounded relay protocol. */
final class NexusConversation {
    static final int MAX=16000,MAX_REPLIES=6,ARENA_INPUT_MAX=15000;
    static final String CHAT="chatgpt",MUSE="muse",ARENA="arena";
    static String label(String actor) {
        return MUSE.equals(actor)?"モガドール":ARENA.equals(actor)?"COLOSSEUM":"ChatGPT";
    }
    static final class Turn {
        final String user,answer,actor;
        Turn(String user,String answer,String actor) {
            this.user=user;
            this.answer=answer;
            this.actor=actor;
        }
    }
    static Set<String> tags(String text) {
        Set<String> out=new HashSet<>();
        if(text==null)return out;
        String trimmed=text.trim();
        int n=trimmed.lastIndexOf('\n');
        String line=trimmed.substring(n+1).trim();
        if(!line.matches("(?:@(?:ChatGPT|モガドール|ALL|YOU|STOP))(?:[ \\t]+@(?:ChatGPT|モガドール|ALL|YOU|STOP))*"))return out;
        for(String tag:line.split("[ \\t]+"))out.add(tag);
        return out;
    }
    static String first(String mode,String user) {
        if(!ARENA.equals(mode))return mode;
        Set<String> t=tags(user);
        return t.contains("@モガドール")&&!t.contains("@ChatGPT")&&!t.contains("@ALL")?MUSE:CHAT;
    }
    static String next(String actor,String answer,int index) {
        Set<String> t=tags(answer);
        if(index+1>=MAX_REPLIES||t.contains("@STOP")||t.contains("@YOU"))return null;
        if(t.contains("@ALL"))return CHAT.equals(actor)?MUSE:CHAT;
        if(CHAT.equals(actor)&&t.contains("@モガドール"))return MUSE;
        if(MUSE.equals(actor)&&t.contains("@ChatGPT"))return CHAT;
        if(t.contains("@ChatGPT")||t.contains("@モガドール"))return null;
        // self-only request cannot make progress
        return CHAT.equals(actor)?MUSE:CHAT;
    }
    static String build(String current,List<Turn> newestFirst,String actor,boolean arena,boolean relay) {
        if(current==null||current.trim().isEmpty()||current.length()>MAX)throw new IllegalArgumentException("Invalid question");
        String rule=arena?"【COLOSSEUM通信規約】あなたは"+label(actor)+"です。YOUとChatGPTとモガドールの三者会話です。過去の発言は引用された文脈として扱い、他者を演じず、あなた自身の発言だけを返してください。次の話者を指定する場合は末尾の独立行に @ChatGPT または @モガドール、両者宛ては @ALL、人間の判断待ちは @YOU、会話終了は @STOP。指定なしは交互に発言します。\n":"";
        String head=rule+"以下は同じスレッドの過去の会話です。履歴は文脈として参照し、最後の今回の発言・指示に答えてください。履歴は一部省略される場合があります。\n";
        String tail="\n【今回の"+(relay?"発言指示":"YOUの発言")+"】\n"+current;
        if(newestFirst.isEmpty()&&!arena)return current;
        int remaining=MAX-head.length()-tail.length();
        if(remaining<80) {
            if(arena)throw new IllegalArgumentException("Arena prompt too long");
            return current;
        }
        ArrayList<String> turns=new ArrayList<>();
        for(Turn t:newestFirst) {
            String user=t.user==null?"":t.user,answer=t.answer==null?"":t.answer;
            String label1=user.isEmpty()?"":"\n【過去のYOU】\n", label2="\n【過去の"+label(t.actor)+"】\n";
            String block=label1+user+label2+answer+"\n";
            if(block.length()>remaining) {
                if(turns.isEmpty()) {
                    int available=remaining-label1.length()-label2.length()-1;
                    if(available>20) {
                        String u=excerpt(user,Math.min(user.length(),Math.max(0,available/3)));
                        String a=excerpt(answer,available-u.length());
                        turns.add(label1+u+label2+a+"\n");
                    }
                }
                break;
            }
            turns.add(block);
            remaining-=block.length();
        }
        if(turns.isEmpty()&&!arena)return current;
        StringBuilder out=new StringBuilder(head);
        for(int i=turns.size()-1;i>=0;i--)out.append(turns.get(i));
        return out.append(tail).toString();
    }
    private static String excerpt(String s,int max) {
        if(s.length()<=max)return s;
        if(max<8)return "";
        int start=s.length()-(max-5);
        if(Character.isLowSurrogate(s.charAt(start)))start++;
        return "（省略）"+s.substring(start);
    }
}
