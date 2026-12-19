package com.gearprint;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** One observed bite/dose; amounts are stored in twelfths of a GP to avoid rounding each dose. */
final class SupplyUsage {
    private static final Pattern DOSES=Pattern.compile("^(.*?)\\s*\\(([1-4])\\)$");
    private static final Pattern FRACTION=Pattern.compile("^(?:[12]/[23] |half (?:of a |of an )?|slice of )",Pattern.CASE_INSENSITIVE);
    final String key, base;
    final boolean drink;
    final int portions;
    final int fullPortions;
    private SupplyUsage(String key,String base,boolean drink,int portions,int fullPortions){
        this.key=key;this.base=base;this.drink=drink;this.portions=portions;this.fullPortions=fullPortions;
    }
    static SupplyUsage from(String name,boolean drink){
        if(name==null||name.isEmpty()||name.equalsIgnoreCase("null"))return null;
        Matcher m=DOSES.matcher(name);
        if(drink&&m.matches()){
            String base=m.group(1).trim();
            return new SupplyUsage(base+" (doses)",base,true,Integer.parseInt(m.group(2)),4);
        }
        String base=FRACTION.matcher(name).replaceFirst("");
        String lower=base.toLowerCase(Locale.ROOT);
        int full=(!drink&&lower.contains("pizza")||!drink&&lower.contains("pie"))?2:!drink&&lower.endsWith("cake")?3:1;
        int remaining=name.startsWith("2/3 ")?2:name.startsWith("1/3 ")||name.startsWith("1/2 ")||name.toLowerCase(Locale.ROOT).startsWith("half ")||name.toLowerCase(Locale.ROOT).startsWith("slice of ")?1:full;
        return new SupplyUsage(base+(full>1?" (portions)":""),base,drink,remaining,full);
    }
    boolean confirms(String message){
        String msg=message.toLowerCase(Locale.ROOT);
        if(drink?!msg.startsWith("you drink "):!msg.startsWith("you eat "))return false;
        String n=base.toLowerCase(Locale.ROOT);
        return Pattern.compile("(?<![a-z0-9])"+Pattern.quote(n)+"(?![a-z0-9])").matcher(msg).find();
    }
    long cost(long price,int portions){return price<=0?-1:price*12/Math.max(1,portions);}
}
