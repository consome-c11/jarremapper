package com.test;

import org.objectweb.asm.*;
import org.objectweb.asm.commons.ClassRemapper;
import org.objectweb.asm.commons.Remapper;
import org.objectweb.asm.tree.ClassNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.jar.JarEntry;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;

public class JarRemapper {

    private final TinyMapping mapping;

    private final Map<String, ClassNode> classNodes = new HashMap<>();

    private final Map<String, byte[]> classBytes = new HashMap<>();

    private final Map<String, byte[]> otherEntries = new LinkedHashMap<>();

    private final Set<String> classEntryNames = new HashSet<>();

    public JarRemapper(TinyMapping mapping) {
        this.mapping = mapping;
    }

    public void remap(Path inputJar, Path outputJar) throws IOException {
        loadJar(inputJar);

        System.out.println("Loaded " + classNodes.size() + " classes, " + otherEntries.size() + " other entries");

        Remapper asmRemapper = new Remapper() {
            @Override
            public String map(String internalName) {
                return mapping.mapClass(internalName);
            }

            @Override
            public String mapMethodName(String owner, String name, String descriptor) {
                return findMethodName(owner, name, descriptor, new HashSet<>());
            }

            @Override
            public String mapFieldName(String owner, String name, String descriptor) {
                return findFieldName(owner, name, descriptor, new HashSet<>());
            }

            @Override
            public String mapDesc(String descriptor) {
                return remapDescriptor(descriptor);
            }

            @Override
            public String mapSignature(String signature, boolean typeSignature) {
                if (signature == null) return null;
                try {
                    return super.mapSignature(signature, typeSignature);
                } catch (Exception e) {
                    return signature;
                }
            }
        };

        try (JarOutputStream jos = new JarOutputStream(Files.newOutputStream(outputJar))) {
            int remappedCount = 0;

            for (Map.Entry<String, byte[]> entry : classBytes.entrySet()) {
                String originalClassName = entry.getKey();
                byte[] originalBytes = entry.getValue();

                try {
                    ClassReader cr = new ClassReader(originalBytes);
                    ClassWriter cw = new ClassWriter(0);
                    ClassVisitor cv = new ClassRemapper(cw, asmRemapper);
                    cr.accept(cv, 0);

                    byte[] remappedBytes = cw.toByteArray();
                    String remappedClassName = asmRemapper.map(originalClassName);
                    String newEntryName = remappedClassName + ".class";

                    JarEntry newEntry = new JarEntry(newEntryName);
                    jos.putNextEntry(newEntry);
                    jos.write(remappedBytes);
                    jos.closeEntry();
                    remappedCount++;
                } catch (Exception e) {
                    System.err.println("Warning: failed to remap " + originalClassName + ": " + e.getMessage());
                    String remappedClassName = asmRemapper.map(originalClassName);
                    JarEntry newEntry = new JarEntry(remappedClassName + ".class");
                    jos.putNextEntry(newEntry);
                    jos.write(originalBytes);
                    jos.closeEntry();
                    remappedCount++;
                }
            }

            int skippedClassEntries = 0;
            for (Map.Entry<String, byte[]> entry : otherEntries.entrySet()) {
                String name = entry.getKey();
                if (name.endsWith(".class") || classEntryNames.contains(name)) {
                    skippedClassEntries++;
                    continue;
                }
                JarEntry newEntry = new JarEntry(name);
                jos.putNextEntry(newEntry);
                jos.write(entry.getValue());
                jos.closeEntry();
            }

            if (skippedClassEntries > 0) {
                System.out.println("Skipped " + skippedClassEntries + " original class entries from output");
            }

            System.out.println("Remapped " + remappedCount + " classes, copied " + (otherEntries.size() - skippedClassEntries) + " other entries");
        }

        System.out.println("Output: " + outputJar);
    }

    private void loadJar(Path inputJar) throws IOException {
        try (JarFile jarFile = new JarFile(inputJar.toFile())) {
            Enumeration<JarEntry> entries = jarFile.entries();
            while (entries.hasMoreElements()) {
                JarEntry entry = entries.nextElement();
                String entryName = entry.getName();

                try (InputStream is = jarFile.getInputStream(entry)) {
                    byte[] bytes = is.readAllBytes();
                    if (entryName.endsWith(".class")) {
                        try {
                            ClassReader cr = new ClassReader(bytes);
                            ClassNode cn = new ClassNode();
                            cr.accept(cn, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                            classNodes.put(cn.name, cn);
                            classBytes.put(cn.name, bytes);
                            classEntryNames.add(entryName);
                        } catch (Exception e) {
                            otherEntries.put(entryName, bytes);
                        }
                    } else {
                        otherEntries.put(entryName, bytes);
                    }
                }
            }
        }
    }

    private String findMethodName(String owner, String name, String descriptor, Set<String> visited) {
        if (owner == null || visited.contains(owner)) return name;
        visited.add(owner);

        String result = mapping.mapMethod(owner, name, descriptor);
        if (!result.equals(name)) return result;

        ClassNode cn = classNodes.get(owner);
        if (cn == null) return name;

        if (cn.superName != null) {
            String r = findMethodName(cn.superName, name, descriptor, visited);
            if (!r.equals(name)) return r;
        }

        if (cn.interfaces != null) {
            for (String iface : cn.interfaces) {
                String r = findMethodName(iface, name, descriptor, visited);
                if (!r.equals(name)) return r;
            }
        }

        return name;
    }

    private String findFieldName(String owner, String name, String descriptor, Set<String> visited) {
        if (owner == null || visited.contains(owner)) return name;
        visited.add(owner);

        String result = mapping.mapField(owner, name, descriptor);
        if (!result.equals(name)) return result;

        ClassNode cn = classNodes.get(owner);
        if (cn == null) return name;

        if (cn.superName != null) {
            String r = findFieldName(cn.superName, name, descriptor, visited);
            if (!r.equals(name)) return r;
        }

        if (cn.interfaces != null) {
            for (String iface : cn.interfaces) {
                String r = findFieldName(iface, name, descriptor, visited);
                if (!r.equals(name)) return r;
            }
        }

        return name;
    }

    private String remapDescriptor(String descriptor) {
        StringBuilder sb = new StringBuilder(descriptor.length());
        int i = 0;
        while (i < descriptor.length()) {
            char c = descriptor.charAt(i);
            if (c == 'L') {
                int semi = descriptor.indexOf(';', i + 1);
                if (semi == -1) {
                    sb.append(descriptor, i, descriptor.length());
                    break;
                }
                String className = descriptor.substring(i + 1, semi);
                String mapped = mapping.mapClass(className);
                sb.append('L').append(mapped).append(';');
                i = semi + 1;
            } else {
                sb.append(c);
                i++;
            }
        }
        return sb.toString();
    }
}
