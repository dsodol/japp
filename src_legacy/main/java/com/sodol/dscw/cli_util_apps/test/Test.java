package com.sodol.dscw.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

public class Test {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    public static void main(String[] args) {
        Path wd = Path.of("C:\\Users\\dsodo\\project\\2026\\dscw");
        AppLogger.initializeWithConsole(wd, Test.class, Level.DEBUG);

        log.info("Test started");
        log.debug("Debug message");
    }
}
