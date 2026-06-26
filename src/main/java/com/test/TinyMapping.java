package com.test;

import java.util.HashMap;
import java.util.Map;

public class TinyMapping {
    public final Map<String, String> classes = new HashMap<>();
    public final Map<String, String> methods = new HashMap<>();
    public final Map<String, String> fields = new HashMap<>();

    public String mapClass(String official) {
        return classes.getOrDefault(official, official);
    }

    public String mapDesc(String officialDesc) {
        if (officialDesc == null) return null;
        StringBuilder sb = new StringBuilder(officialDesc.length());
        int i = 0;
        while (i < officialDesc.length()) {
            char c = officialDesc.charAt(i);
            if (c == 'L') {
                int semi = officialDesc.indexOf(';', i + 1);
                if (semi == -1) {
                    sb.append(officialDesc, i, officialDesc.length());
                    break;
                }
                String className = officialDesc.substring(i + 1, semi);
                sb.append('L').append(mapClass(className)).append(';');
                i = semi + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    public String mapMethod(String owner, String name, String descriptor) {
        String key = buildKey(owner, descriptor, name);
        return methods.getOrDefault(key, name);
    }

    public String mapField(String owner, String name, String descriptor) {
        String key = buildKey(owner, descriptor, name);
        return fields.getOrDefault(key, name);
    }

    public static String buildKey(String owner, String desc, String name) {
        return owner + "\t" + desc + "\t" + name;
    }
}
