package com.sodol.japp.dsml.md_parser_old_do_not_use;

import com.vladsch.flexmark.util.ast.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

public class MD_TextBlockParser {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    protected static String extractPlainText(Node node) {
        String s = node.getChars().unescape();
        log.info("{} -> {}", node, s);
        return s;
    }
}
