package com.sodol.japp.subapps.tinymce_editor;

/**
 * On-disk envelope for TinyMCE editor files.
 *
 * Files on disk are full HTML documents (DOCTYPE, head with styles, body).
 * The editor works with the body fragment only. wrap/unwrap are the two and
 * only crossings between these two representations.
 *
 * To change what's on disk (e.g. add a CSS rule, change charset, swap font),
 * change BODY_OPEN/BODY_CLOSE/HEAD_TEMPLATE here. Two places in the code call
 * this: TinyMceEditorFrame load and save. Nothing else.
 *
 * NOTE: the style rule below is mirrored by content_style in
 * data/tinymce/editor.html so the same look is visible inside the editor.
 * Keep both in sync when changing the visual definition.
 */
public final class TinyMceEnvelope {

    private static final String HEAD = """
            <!DOCTYPE html>
            <html>
            <head>
            <meta charset="UTF-8">
            <style>
            div.code-block {
                border: 1px solid #cccccc;
                background-color: #f5f5f5;
                padding: 6px 8px;
                font-family: "JetBrains Mono", Consolas, "Courier New", monospace;
                font-variant-ligatures: none;
                white-space: pre;
            }
            </style>
            </head>
            <body>
            """;

    private static final String TAIL = "\n</body>\n</html>\n";

    private static final String BODY_OPEN_TAG = "<body>";
    private static final String BODY_CLOSE_TAG = "</body>";

    private TinyMceEnvelope() {}

    public static String wrap(String body) {
        return HEAD + body + TAIL;
    }

    /**
     * Extract the body fragment from a wrapped file. If the input does not
     * appear to be envelope-wrapped (no body tags found), it is returned
     * unchanged — this lets legacy body-only files load without migration.
     */
    public static String unwrap(String fileContent) {
        if (fileContent == null) return "";
        int openIdx = fileContent.indexOf(BODY_OPEN_TAG);
        if (openIdx < 0) return fileContent;
        int contentStart = openIdx + BODY_OPEN_TAG.length();
        int closeIdx = fileContent.lastIndexOf(BODY_CLOSE_TAG);
        if (closeIdx < contentStart) return fileContent;
        String body = fileContent.substring(contentStart, closeIdx);
        if (body.startsWith("\n")) body = body.substring(1);
        if (body.endsWith("\n")) body = body.substring(0, body.length() - 1);
        return body;
    }
}
