package com.sodol.japp.cli_util_apps.test;

import ch.qos.logback.classic.Level;
import com.sodol.infra.AppLogger;
import com.sodol.japp.ui.GdiOffscreenDrawingSurface;
import com.sodol.japp.ui.IFontRef;
import com.sodol.japp.ui.LogicalFontData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.nio.file.Path;

public class TestMonospaceLineHeight {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());
    private static final Path WORKING_DIR = Path.of("C:\\Users\\dsodo\\project\\2026\\japp");

    public static void logFont(IFontRef fontRef) {
        log.info("Name: {} cell height: {} char body height: {} ascent: {}",
                fontRef.getName(),
                fontRef.getCellHeight(),
                fontRef.getCharacterBodyHeight(),
                fontRef.getAscent()
        );
    }

    public static void main(String[] args) throws Exception {
        AppLogger.initializeWithConsole(WORKING_DIR, MethodHandles.lookup().lookupClass(), Level.TRACE);

        log.info("start");

        GdiOffscreenDrawingSurface surface = GdiOffscreenDrawingSurface.create(100, 100);

        LogicalFontData logicalFontData = new LogicalFontData("Segoe UI", 12);
        LogicalFontData ldfMono = new LogicalFontData("Consolas", 12);

        IFontRef frSegoe = surface.getOrCreateFontRef(logicalFontData);
        IFontRef frMono = surface.getOrCreateFontRef(ldfMono);


        logFont(frSegoe);

        logFont(frMono);


        log.info("end");
    }

}
