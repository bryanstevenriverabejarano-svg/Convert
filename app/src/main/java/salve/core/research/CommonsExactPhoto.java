package salve.core.research;

import com.google.gson.*;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.text.Normalizer;
import java.util.Locale;
import java.util.regex.Pattern;

/** Data-only public encyclopedia thumbnail metadata; no login, no model-generated URL, no visual truth claim. */
public final class CommonsExactPhoto {
    private CommonsExactPhoto(){}
    static final Pattern FILE=Pattern.compile("(?iu)^[^/\\\\:?&#%\\p{Cntrl}]{1,180}\\.(?:jpg|jpeg|png|webp)$");
    static final Pattern SUBJECT=Pattern.compile("^[\\p{L}\\p{M}\\p{N}][\\p{L}\\p{M}\\p{N} _()-]{0,80}$");
    static final Pattern LICENSE=Pattern.compile("^(?:CC BY(?:-SA)? [234]\\.[05]|CC0(?: 1\\.0)?|Public domain)$",Pattern.CASE_INSENSITIVE);
    static String title(String s){return Normalizer.normalize(s.replace('_',' ').trim().replaceAll(" +"," "),Normalizer.Form.NFC);}
    static String subject(String s){if(s==null)return "";String t=title(s);return SUBJECT.matcher(t).matches()?t:"";}
    static boolean sameTitle(String a,String b){return title(a).equalsIgnoreCase(title(b));}
    static boolean sameFile(String a,String b){return title(a).equals(title(b));}
    static String enc(String s){return URLEncoder.encode(s,StandardCharsets.UTF_8);}
    public static String pageApi(String title,int target){
        String s=subject(title);if(s.isEmpty()||(target!=320&&target!=640))return null;
        return "https://es.wikipedia.org/w/api.php?action=query&format=json&formatversion=2&maxlag=5&redirects=1&prop=pageimages%7Cinfo%7Cpageprops&inprop=url&ppprop=disambiguation&piprop=thumbnail%7Cname&pilicense=free&pithumbsize="+target+"&titles="+enc(s);
    }
    public static String sourceApi(String file){
        if(file==null||!FILE.matcher(file).matches())return null;
        return "https://commons.wikimedia.org/w/api.php?action=query&format=json&formatversion=2&maxlag=5&prop=imageinfo&iiprop=url%7Cmime%7Cextmetadata&iiextmetadatafilter=LicenseShortName%7CArtist%7CAttributionRequired%7CLicenseUrl&titles="+enc("File:"+file);
    }
    public static final class Photo {public final String article,file,thumbnail;public final int width,height;Photo(String a,String f,String u,int w,int h){article=a;file=f;thumbnail=u;width=w;height=h;}}
    public static final class Attribution {public final String source,license,licenseUrl,author,mime;Attribution(String s,String l,String link,String a,String m){source=s;license=l;licenseUrl=link;author=a;mime=m;}}
    static String str(JsonObject x,String key){JsonElement e=x.get(key);return e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString()?e.getAsString():"";}
    static JsonObject object(JsonObject x,String key){JsonElement e=x.get(key);return e!=null&&e.isJsonObject()?e.getAsJsonObject():new JsonObject();}
    static JsonArray array(JsonObject x,String key){JsonElement e=x.get(key);return e!=null&&e.isJsonArray()?e.getAsJsonArray():new JsonArray();}
    static JsonObject parse(String s){if(s==null||s.length()>128000)throw new IllegalArgumentException();return JsonParser.parseString(s).getAsJsonObject();}
    static int integer(JsonObject o,String key){JsonElement e=o.get(key);if(e==null||!e.isJsonPrimitive()||!e.getAsJsonPrimitive().isNumber())throw new IllegalArgumentException();return e.getAsBigDecimal().intValueExact();}
    static URI https(String raw){if(raw==null||raw.length()>1024)return null;try{URI u=URI.create(raw);if(!"https".equalsIgnoreCase(u.getScheme())||u.getHost()==null||u.getUserInfo()!=null||u.getFragment()!=null||(u.getPort()!=-1&&u.getPort()!=443))return null;return u;}catch(RuntimeException e){return null;}}
    public static boolean alignedThumb(String raw,String file){
        URI u=https(raw);if(u==null||!(u.getHost().equalsIgnoreCase("upload.wikimedia.org")||u.getHost().equalsIgnoreCase("thumb.wikimedia.org")))return false;
        String p=u.getPath();if(p==null||!p.startsWith("/wikipedia/commons/"))return false;
        if(u.getRawQuery()!=null){for(String q:u.getRawQuery().split("&"))if(!q.matches("utm_(?:source|campaign|content)=[a-zA-Z0-9._%-]{1,80}"))return false;}
        String[] parts=p.split("/");for(String part:parts)if(part.equals("..")||part.equals("."))return false;
        return parts.length>=6&&sameFile(parts[parts.length-2],file)&&parts[parts.length-1].matches("(?iu)^[0-9]{2,4}px-.*")&&sameFile(parts[parts.length-1].replaceFirst("^[0-9]+px-",""),file);
    }
    public static Photo parsePage(String asked,String raw){
        if(subject(asked).isEmpty())return null;
        try{JsonObject root=parse(raw);if(root.has("error"))return null;JsonObject q=object(root,"query");JsonArray pages=array(q,"pages");if(pages.size()!=1)return null;JsonObject p=pages.get(0).getAsJsonObject();if(p.has("missing")||p.has("invalid")||object(p,"pageprops").has("disambiguation")||integer(p,"ns")!=0)return null;
            String resolved=str(p,"title"),needle=asked;for(String kind:new String[]{"normalized","redirects"})for(JsonElement item:array(q,kind)){JsonObject step=item.getAsJsonObject();if(sameTitle(needle,str(step,"from")))needle=str(step,"to");}
            if(resolved.isEmpty()||!sameTitle(needle,resolved))return null;
            String article=str(p,"fullurl"),f=str(p,"pageimage");URI a=https(article);if(a==null||!"es.wikipedia.org".equalsIgnoreCase(a.getHost())||a.getRawQuery()!=null||a.getPath()==null||!a.getPath().startsWith("/wiki/")||!sameTitle(a.getPath().substring(6),resolved)||!FILE.matcher(f).matches())return null;
            JsonObject thumb=object(p,"thumbnail");String u=str(thumb,"source");int w=integer(thumb,"width"),h=integer(thumb,"height");if(w<128||h<128||w>1024||h>1024||!alignedThumb(u,f))return null;return new Photo(article,f,u,w,h);
        }catch(RuntimeException e){return null;}
    }
    static String value(JsonObject md,String k){return str(object(md,k),"value");}
    static String licenseLink(String label,String raw){
        if(label.equalsIgnoreCase("Public domain"))return "";
        String expected;if(label.toUpperCase(Locale.ROOT).startsWith("CC0"))expected="/publicdomain/zero/1.0";
        else{String[] parts=label.toLowerCase(Locale.ROOT).split(" ");if(parts.length!=3)return null;expected="/licenses/"+parts[1]+"/"+parts[2];}
        try{URI u=URI.create(raw);if(!("https".equalsIgnoreCase(u.getScheme())||"http".equalsIgnoreCase(u.getScheme()))||!"creativecommons.org".equalsIgnoreCase(u.getHost())||u.getUserInfo()!=null||u.getPort()!=-1||u.getQuery()!=null||u.getFragment()!=null||u.getPath()==null||!u.getPath().replaceFirst("/$","").equals(expected))return null;
            return "https://creativecommons.org"+expected+"/";
        }catch(RuntimeException invalid){return null;}
    }
    public static Attribution parseAttribution(Photo photo,String raw){
        if(photo==null)return null;
        try{JsonObject root=parse(raw);if(root.has("error"))return null;JsonArray pages=array(object(root,"query"),"pages");if(pages.size()!=1)return null;JsonObject p=pages.get(0).getAsJsonObject();if(p.has("missing")||integer(p,"ns")!=6||!sameFile(str(p,"title"),"File:"+photo.file))return null;JsonArray arr=array(p,"imageinfo");if(arr.size()!=1)return null;JsonObject info=arr.get(0).getAsJsonObject();String mime=str(info,"mime"),source=str(info,"descriptionurl");URI u=https(source);if(u==null||!"commons.wikimedia.org".equalsIgnoreCase(u.getHost())||u.getRawQuery()!=null||u.getPath()==null||!u.getPath().startsWith("/wiki/File:")||!sameFile(u.getPath().substring(11),photo.file)||!mime.matches("image/(?:jpeg|png|webp)"))return null;
            JsonObject md=object(info,"extmetadata");String license=value(md,"LicenseShortName"),author=value(md,"Artist").replaceAll("(?is)<(?:script|style)[^>]*>.*?</(?:script|style)>"," ").replaceAll("<[^>]{0,512}>"," ").replaceAll("\\s+"," ").trim();if(!LICENSE.matcher(license).matches()||author.isEmpty()||author.length()>180||author.matches("(?i).*(?:https?://|<|>|\\p{Cntrl}).*"))return null;String link=licenseLink(license,value(md,"LicenseUrl"));if(link==null)return null;return new Attribution(source,license,link,author,mime);
        }catch(RuntimeException e){return null;}
    }
}
