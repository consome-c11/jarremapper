package com.test;

import java.io.BufferedReader;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class TinyMappingParser {

    private static final Map<String, String> PRIMITIVE_MAP = Map.of(
            "int", "I",
            "long", "J",
            "short", "S",
            "byte", "B",
            "double", "D",
            "float", "F",
            "char", "C",
            "boolean", "Z",
            "void", "V"
    );

    public static TinyMapping parse(Path file) throws IOException {
        TinyMapping mapping = new TinyMapping();
        Map<String, String> reverseClasses = new HashMap<>();
        List<String[]> methodEntries = new ArrayList<>();
        List<String[]> fieldEntries = new ArrayList<>();

        try (BufferedReader reader = Files.newBufferedReader(file)) {
            String headerLine = reader.readLine();
            if (headerLine == null) {
                throw new IOException("Empty mapping file");
            }

            String[] header = headerLine.split("\t");
            if (header.length < 3 || !"v1".equals(header[0])) {
                throw new IOException("Not a valid Tiny v1 mapping file: " + headerLine);
            }

            String line;
            while ((line = reader.readLine()) != null) {
                if (line.isEmpty() || line.startsWith("#")) continue;

                String[] parts = line.split("\t");
                if (parts.length < 2) continue;

                switch (parts[0]) {
                    case "CLASS":
                        if (parts.length >= 3) {
                            String official = parts[1];
                            String named = parts[2];
                            mapping.classes.put(official, named);
                            reverseClasses.put(named, official);
                        }
                        break;
                    case "METHOD":
                        if (parts.length >= 5) methodEntries.add(parts);
                        break;
                    case "FIELD":
                        if (parts.length >= 5) fieldEntries.add(parts);
                        break;
                }
            }
        }

        for (String[] parts : methodEntries) {
            String officialOwner = parts[1];
            String fileDesc = parts[2];
            String officialName = parts[3];
            String namedName = parts[4];

            String officialDesc = normalizeAndOfficializeMethodDesc(fileDesc, reverseClasses);

            mapping.methods.put(TinyMapping.buildKey(officialOwner, officialDesc, officialName), namedName);
        }

        for (String[] parts : fieldEntries) {
            String officialOwner = parts[1];
            String fileDesc = parts[2];
            String officialName = parts[3];
            String namedName = parts[4];

            String officialDesc = normalizeAndOfficializeFieldDesc(fileDesc, reverseClasses);

            mapping.fields.put(TinyMapping.buildKey(officialOwner, officialDesc, officialName), namedName);
        }

        System.out.println("Loaded mappings: " +
                mapping.classes.size() + " classes, " +
                mapping.methods.size() + " methods, " +
                mapping.fields.size() + " fields");

        return mapping;
    }

    static String normalizeAndOfficializeMethodDesc(String desc, Map<String, String> reverseClasses) {
        String normalized = normalizeMethodDesc(desc);
        return officializeDesc(normalized, reverseClasses);
    }

    static String normalizeAndOfficializeFieldDesc(String desc, Map<String, String> reverseClasses) {
        String normalized = normalizeFieldDesc(desc);
        return officializeDesc(normalized, reverseClasses);
    }

    private static String officializeDesc(String desc, Map<String, String> reverseClasses) {
        StringBuilder sb = new StringBuilder(desc.length());
        int i = 0;
        while (i < desc.length()) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int semi = desc.indexOf(';', i + 1);
                if (semi == -1) {
                    sb.append(desc, i, desc.length());
                    break;
                }
                String className = desc.substring(i + 1, semi);
                String official = reverseClasses.getOrDefault(className, className);
                sb.append('L').append(official).append(';');
                i = semi + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }

    static String normalizeMethodDesc(String desc) {
        StringBuilder sb = new StringBuilder(desc.length());
        int i = 0;
        while (i < desc.length()) {
            char c = desc.charAt(i);
            if (c == 'L') {
                int semi = desc.indexOf(';', i);
                if (semi != -1) {
                    sb.append(desc, i, semi + 1);
                    i = semi + 1;
                } else {
                    sb.append(c);
                    i++;
                }
            } else if (c == '(' || c == ')' || isPrimitiveCode(c) || c == '[') {
                sb.append(c);
                i++;
            } else {
                int end = i;
                while (end < desc.length() && desc.charAt(end) != ';' && desc.charAt(end) != ')' && desc.charAt(end) != '(') {
                    end++;
                }
                String token = desc.substring(i, end);
                if (!token.isEmpty() && (token.contains("/") || token.contains("$"))) {
                    sb.append('L').append(token).append(';');
                } else {
                    sb.append(token);
                }
                i = end;
            }
        }
        return sb.toString();
    }

    static String normalizeFieldDesc(String desc) {
        if (PRIMITIVE_MAP.containsKey(desc)) {
            return PRIMITIVE_MAP.get(desc);
        }

        if (isAsmFieldDesc(desc)) {
            return desc;
        }

        int arrayDims = 0;
        int start = 0;
        while (start < desc.length() && desc.charAt(start) == '[') {
            arrayDims++;
            start++;
        }

        if (start < desc.length()) {
            String elementType = desc.substring(start);

            if (PRIMITIVE_MAP.containsKey(elementType)) {
                return "[".repeat(arrayDims) + PRIMITIVE_MAP.get(elementType);
            }

            if (elementType.contains("/") || elementType.contains("$")) {
                return "[".repeat(arrayDims) + "L" + elementType + ";";
            }

            if (elementType.length() == 1 && isPrimitiveCode(elementType.charAt(0))) {
                return "[".repeat(arrayDims) + elementType;
            }
        }

        return "[".repeat(arrayDims) + "L" + desc.substring(start) + ";";
    }

    private static boolean isPrimitiveCode(char c) {
        return "IJSBDFCZV".indexOf(c) >= 0;
    }

    private static boolean isAsmFieldDesc(String desc) {
        if (desc.isEmpty()) return false;
        if (desc.length() == 1 && isPrimitiveCode(desc.charAt(0))) return true;
        if (desc.startsWith("L") && desc.endsWith(";")) return true;
        if (desc.startsWith("[")) return true;
        return false;
    }
}
