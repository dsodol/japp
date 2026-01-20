package com.sodol.dscw.cli_util_apps.test;

import java.io.IOException;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;

public class PathValidatorTest {

    static Path toRealPathLenient(Path path) throws IOException {
        try {
            return path.toRealPath();
        } catch (NoSuchFileException e) {
            return Path.of(e.getFile());
        }
    }

    public static void main(String[] args) {
        String[] testPaths = {
            // Existing file
            "C:/Users/dsodo/project/2026/dscw/CLAUDE.md",
            // Non-existent file in existing dir
            "C:/Users/dsodo/project/2026/dscw/NONEXISTENT.md",
            // Path with .. through existing dir
            "C:/Users/dsodo/project/2026/dscw/../dscw/CLAUDE.md",
            // Path with .. that cancels non-existent dir
            "C:/Users/dsodo/project/2026/nonexistent/../dscw/CLAUDE.md",
            // Deeply non-existent
            "C:/Users/dsodo/project/2026/dscw/a/b/c/deep.txt",
            // Relative path
            "src/main/java/com/sodol/dscw/cli_util_apps/PathValidatorTest.java",
            // Invalid - empty
            "",
        };

        for (String testPath : testPaths) {
            System.out.println("Input: " + testPath);
            try {
                Path result = toRealPathLenient(Path.of(testPath));
                System.out.println("  Result: " + result);
            } catch (Exception e) {
                System.out.println("  Exception: " + e.getClass().getSimpleName() + " - " + e.getMessage());
            }
            System.out.println();
        }
    }
}
