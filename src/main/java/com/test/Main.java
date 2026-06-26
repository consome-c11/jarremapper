package com.test;

import java.nio.file.Path;
import java.nio.file.Paths;

public class Main {
    public static void main(String[] args) {
        if (args.length < 3) {
            System.err.println("Usage: java -jar jarremapper.jar <input.jar> <output.jar> <mappings.tiny>");
            System.err.println("  Tiny v1 format: v1\\tofficial\\tnamed");
            System.exit(1);
        }

        Path inputJar = Paths.get(args[0]);
        Path outputJar = Paths.get(args[1]);
        Path mappingsFile = Paths.get(args[2]);

        try {
            System.out.println("=== JAR Remapper ===");
            System.out.println("Input:    " + inputJar);
            System.out.println("Output:   " + outputJar);
            System.out.println("Mappings: " + mappingsFile);
            System.out.println();

            TinyMapping mapping = TinyMappingParser.parse(mappingsFile);

            JarRemapper remapper = new JarRemapper(mapping);
            remapper.remap(inputJar, outputJar);

            System.out.println();
            System.out.println("Done!");
        } catch (Exception e) {
            System.err.println("Error: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        }
    }
}
