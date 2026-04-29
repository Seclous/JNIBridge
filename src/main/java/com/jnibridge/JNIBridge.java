package com.jnibridge;

import com.jnibridge.annotations.DiscardPolymorphism;
import com.jnibridge.generator.compose.jni.ClassInfoJNIComposer;
import com.jnibridge.generator.compose.jni.helper.JniBridgeExceptionComposer;
import com.jnibridge.generator.compose.jni.helper.JniBridgeHandleComposer;
import com.jnibridge.generator.compose.jni.helper.polymorphism.PolymorphicHelperComposer;
import com.jnibridge.generator.model.ClassInfo;
import com.jnibridge.generator.model.extractor.ClassInfoExtractor;
import com.jnibridge.generator.scanner.ClassScanner;
import com.jnibridge.nativeaccess.IPointer;
import com.jnibridge.utils.FileWriterUtils;
import com.jnibridge.utils.ResourceUtils;
import org.jetbrains.annotations.NotNull;

import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The {@code JNIBridge} class provides functionality to generate JNI (Java Native Interface)
 * header files for given Java classes.
 * <p>
 * These headers can be used for creating native
 * implementations in C/C++ that interact with Java classes.
 * </p>
 *
 * @author Fitor Avdiji
 * @version 1.0.0
 */
public class JNIBridge {

    /**
     * Constructor.
     */
    private JNIBridge() { }

    /**
     * Generates JNI interface header files (.jni.h) for the specified Java classes.
     *
     * @param outPath        the output directory where the generated JNI header files will be stored.
     *                       If the directory does not exist, it will be created.
     * @param classes        fully qualified names of the classes/packages to generate JNI headers for.
     * @param nativeIncludes All C++ includes needed for the mapping.
     * @param customJNIFiles Resource-Paths, to include centralized, custom JNI-code.
     * @throws RuntimeException if a header file cannot be created or written.
     */
    public static void generateJNIInterface(@NotNull final Path outPath, @NotNull final String[] classes, @NotNull final String[] nativeIncludes, @NotNull final Map<Path, String> customJNIFiles) {

        // extract all classes to map
        List<Class<?>> classesToMap = ClassScanner.getClassesToMap(classes);

        // @formatter:off
        // map classes to map/extracted class-infos
        Map<Class<?>, ClassInfo> classMappings = classesToMap.stream()
                .collect(Collectors.toMap(
                        clazz -> clazz,
                        clazz -> ClassInfoExtractor.extract(clazz, classesToMap)
                ));

        // generate the JniBridgeHandle - helper file.
        generateJniBridgeHandle(outPath, Arrays.stream(nativeIncludes).collect(Collectors.toList()));

        // generate the JniBridge Exception-handler file.
        generateJniBridgeExceptionHandler(outPath);

        // generate the polymorphic helper files.
        generatePolymorphicHelpers(
                outPath,
                classMappings.values().stream()
                        .filter(classInfo -> IPointer.class.isAssignableFrom(classInfo.getClazz()))
                        .collect(Collectors.toList()));

        // generate any user-defined custom files.
        generateCustomJNIFiles(customJNIFiles);
        // @formatter:on

        // generate the 'actual' JNI files...
        createJNIFiles(outPath, classMappings);
    }

    /**
     * Generates JNI interface header files (.jni.h) for the specified Java classes.
     *
     * @param outPath        the output directory where the generated JNI header files will be stored.
     *                       If the directory does not exist, it will be created.
     * @param classes        fully qualified names of the classes/packages to generate JNI headers for.
     * @param nativeIncludes An array of C++ includes.
     * @throws RuntimeException if a header file cannot be created or written.
     */
    @SuppressWarnings("unused")
    public static void generateJNIInterface(@NotNull final Path outPath, @NotNull final String[] classes, @NotNull final String[] nativeIncludes) {
        generateJNIInterface(outPath, classes, nativeIncludes, new HashMap<>());
    }

    /**
     * Method creates actual .jni.cpp files for the corresponding java classes.
     *
     * @param outPath       The output path of the generated JNI-File.
     * @param classMappings The generated JNI-Content.
     */
    private static void createJNIFiles(@NotNull final Path outPath, @NotNull final Map<Class<?>, ClassInfo> classMappings) {
        for (Map.Entry<Class<?>, ClassInfo> classMapping : classMappings.entrySet()) {

            // compute the output path of the generated jni-file (reflects the package path)
            Class<?> clazz = classMapping.getKey();
            Path classPackageAsPath = Paths.get(clazz.getPackage().getName().replace(".", "/"));
            Path actualPath = outPath.resolve(classPackageAsPath);

            // compose and write the jni-file...
            FileWriterUtils.writeIfModified(actualPath, ResourceUtils.getFilename(clazz, "jni", "cpp"), new ClassInfoJNIComposer(classMapping.getValue()).compose());
        }
    }

    /**
     * Generate the file, which the JNIBridge uses internally, to handle mapping logic.
     */
    private static void generateJniBridgeHandle(@NotNull final Path outPath, Collection<String> allNativeIncludes) {
        final Path internalPath = Paths.get(outPath.toString(), "internal");

        // create the corresponding internal files...
        FileWriterUtils.writeIfModified(internalPath, JniBridgeHandleComposer.INTERNAL_FILENAME, new JniBridgeHandleComposer(allNativeIncludes).compose());
    }

    /**
     * @param outPath The output path of the generated JNI-File.
     */
    private static void generateJniBridgeExceptionHandler(@NotNull final Path outPath) {
        final Path internalPath = Paths.get(outPath.toString(), "internal");

        FileWriterUtils.writeIfModified(internalPath, JniBridgeExceptionComposer.FILENAME, new JniBridgeExceptionComposer().compose());
    }

    /**
     * Generate the polymorphic helper, header files.
     *
     * @param outPath         Out-path of the Polymorphic helper files.
     * @param iPointerClasses Classes, that implement the {@link IPointer} interface.
     */
    private static void generatePolymorphicHelpers(@NotNull final Path outPath, Collection<ClassInfo> iPointerClasses) {
        final Path internalPath = Paths.get(outPath.toString(), "internal/polymorphism");

        List<String> convenienceHeaderIncludes = new ArrayList<>();
        for (ClassInfo classInfo : iPointerClasses) {

            if (classInfo.getClazz().isAnnotationPresent(DiscardPolymorphism.class)) { continue; }

            String filename = String.format("%s.helper.jni.hpp", classInfo.getFullCType());
            filename = filename.replace("::", "_").replace("<", "_").replace(">", "");

            FileWriterUtils.writeIfModified(internalPath, filename, new PolymorphicHelperComposer(classInfo).compose());
            convenienceHeaderIncludes.add(String.format("#include \"polymorphism/%s\"", filename));
        }
        generatePolymorphicHelperConvenienceHeader(outPath, convenienceHeaderIncludes);
    }

    /**
     * Generate a convenience header for the polymorphic headers.
     *
     * @param outPath  The out-path of the convenience file.
     * @param includes All polymorphic helper file-includes.
     */
    private static void generatePolymorphicHelperConvenienceHeader(@NotNull final Path outPath, @NotNull final Collection<String> includes) {
        final Path internalPath = Paths.get(outPath.toString(), "internal");

        final StringBuilder result = new StringBuilder();
        result.append("#pragma once\n");
        includes.forEach(include -> result.append("\n").append(include));

        FileWriterUtils.writeIfModified(internalPath, PolymorphicHelperComposer.FILENAME, result.toString());
    }

    /**
     * Generate Custom-JNI files if any have been generated.
     *
     * @param customFiles A Map of file paths and the desired content.
     */
    private static void generateCustomJNIFiles(@NotNull final Map<Path, String> customFiles) {
        for (final Map.Entry<Path, String> entry : customFiles.entrySet()) {
            final Path filePath = entry.getKey();

            final String content = ResourceUtils.load(entry.getValue());
            FileWriterUtils.writeIfModified(filePath.getParent(), filePath.toFile().getName(), content);
        }
    }
}
