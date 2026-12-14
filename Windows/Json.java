package net.darremote.mobile;
import com.google.gson.*;
class JSONException extends RuntimeException{}
class JSONArray{JsonArray a=new JsonArray();void put(String p){a.add(p);}}
class JSONObject{
 JsonObject o=new JsonObject();
 JSONObject(){} JSONObject(String s){o=JsonParser.parseString(s).getAsJsonObject();}
 JSONObject put(String key,Object value){o.add(key,value instanceof JSONObject j?j.o:value instanceof JSONArray a?a.a:new Gson().toJsonTree(value));return this;}
 String optString(String key){return optString(key,"");}
 String optString(String key,String def){return o.has(key)&&o.get(key).isJsonPrimitive()?o.get(key).getAsString():def;}
 boolean optBoolean(String key,boolean def){return o.has(key)&&o.get(key).isJsonPrimitive()?o.get(key).getAsBoolean():def;}
 JSONObject optJSONObject(String key){if(!o.has(key)||!o.get(key).isJsonObject())return null;JSONObject a=new JSONObject();a.o=o.getAsJsonObject(key);return a;}
 public String toString(){return o.toString();}
}
