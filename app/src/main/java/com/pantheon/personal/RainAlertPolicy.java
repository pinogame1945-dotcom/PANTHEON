package com.pantheon.personal;

import java.util.List;

/** Pure policy: time must be future, unknown is not dry, alerts are event-scoped. */
final class RainAlertPolicy {
    static final long MIN=60000L;
    static final int START=1,STOP=2,STRONG=3,PREDICTED=4;
    static final class Event {
        final int kind,level; final long at;
        Event(int kind,int level,long at){this.kind=kind;this.level=level;this.at=at;}
    }
    static Event choose(int current,List<JmaNowcast.Frame> frames,long now){
        JmaNowcast.Frame firstWet=null,strong=null,firstDry=null;
        int dryCount=0;
        long previous=0;
        for(JmaNowcast.Frame f:frames){
            if(f.at<=now||f.at>now+30*MIN)continue;
            if(previous!=0&&f.at-previous!=5*MIN){firstDry=null;dryCount=0;}
            previous=f.at;
            if(f.level>=2&&f.level<=9){
                if(firstWet==null)firstWet=f;
                if(f.level>=6&&strong==null)strong=f;
            }
            if(f.level==1){if(firstDry==null)firstDry=f;dryCount++;}
            else {firstDry=null;dryCount=0;}
        }
        if(current<=1&&firstWet!=null)
            return new Event(current==1?START:PREDICTED,firstWet.level,firstWet.at);
        if(current>=2&&current<6&&strong!=null)return new Event(STRONG,strong.level,strong.at);
        if(current>=2&&dryCount>=3&&previous>=now+25*MIN)
            return new Event(STOP,1,firstDry.at);
        return null;
    }
    static boolean duplicate(long lastSent,long lastAt,int lastKind,Event e,long now){
        if(lastSent<=0||now<lastSent||now-lastSent>=90*MIN)return false;
        boolean a=lastKind==START||lastKind==PREDICTED,b=e.kind==START||e.kind==PREDICTED;
        return (lastKind==e.kind||a&&b)&&Math.abs(lastAt-e.at)<=45*MIN;
    }
}
