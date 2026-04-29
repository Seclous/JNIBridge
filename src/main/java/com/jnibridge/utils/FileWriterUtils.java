package com.jnibridge.utils;

import com.jnibridge.exception.JniBridgeException;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

public class FileWriterUtils {

    /**
     * Write a file to the specified directory without modifying it if it already exists with the same content.
     * @param directory The directory to write the file to.
     * @param filename The filename to write.
     * @param content The content to write.
     */
    public static void writeIfModified(Path directory, String filename, String content) {
        Path filePath = directory.resolve(filename);

        try {
            Files.createDirectories(directory);

            if (Files.exists(filePath)) {
                String existingContent = new String(Files.readAllBytes(filePath), StandardCharsets.UTF_8);

                // Do not modify files with unchanged content so CMake does not recompile
                if (existingContent.equals(content)) {
                    return;
                }
            }

            Files.write(filePath, content.getBytes(StandardCharsets.UTF_8));
        } catch (IOException e) {
            throw new JniBridgeException(String.format("Unable to create file: %s", filePath), e);
        }
    }
}
