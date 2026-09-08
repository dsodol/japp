package com.sodol.japp.shared;

import com.sodol.japp.core.cfg.DS_Cfg;
import com.sodol.japp.core.cfg.DS_Key;
import com.sodol.japp.core.cfg.DS_ORM;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * A named set of files plus the rule that turns a local path into a re-read instruction.
 *
 * <p>Two kinds of set exist and they differ only in where they are stored. A frame's <b>local</b>
 * set rides in that frame's persistence suffix and belongs to it alone. A <b>permanent</b> set
 * lives in the shared library file (see {@link FileSetStore}) and any frame may choose it. The
 * class is the same either way, which is what lets a local set be promoted into the library
 * without converting anything.
 *
 * <p>The transform exists because someone else does the reading. The paths are local, but a web
 * chat reaches the same files through cloud storage under a different root, so the instruction
 * has to name the file the way the reader sees it. Stripping
 * {@code C:\Users\me\project\elog\elog_design} with an empty replacement, under a template
 * reading "re-read from dropbox" followed by the path placeholder, turns a local design file into
 * {@code re-read from dropbox \elog_dropbox\spec.md}.
 */
public class FileSet implements DS_Cfg {

    /** Placeholder in {@link #lineTemplate}, replaced by the rewritten path. */
    public static final String PATH_PLACEHOLDER = "{path}";

    /** Wording for a set that specifies none. Reproduces the behaviour from before file sets. */
    public static final String DEFAULT_LINE_TEMPLATE = "re-read " + PATH_PLACEHOLDER;

    @DS_ORM @DS_Key protected String id = "";
    @DS_ORM protected String name = "";

    // Transform: strip prefixToStrip off the front of the path, put replacement there instead,
    // then drop the result into lineTemplate.
    @DS_ORM protected String prefixToStrip = "";
    @DS_ORM protected String replacement = "";
    @DS_ORM protected String lineTemplate = DEFAULT_LINE_TEMPLATE;

    @DS_ORM(elementClass = TrackedFileCfg.class)
    protected List<TrackedFileCfg> files = new ArrayList<>();

    /** Required by the ORM, which instantiates rows reflectively before loading them. */
    public FileSet() {
    }

    public FileSet(String name) {
        this.id = UUID.randomUUID().toString();
        this.name = name;
    }

    // =========================================================================
    // Identity
    // =========================================================================

    /**
     * The set's id, minted on first use. Generating lazily rather than demanding one keeps a
     * hand-written or pre-id entry in the library file usable instead of unreferenceable.
     */
    public String getId() {
        if (id == null || id.isBlank()) {
            id = UUID.randomUUID().toString();
        }
        return id;
    }

    public String getName() {
        return name == null ? "" : name;
    }

    public void setName(String name) {
        this.name = name == null ? "" : name;
    }

    /** Name for lists and tree nodes, never blank. */
    public String getDisplayName() {
        String trimmed = getName().trim();
        return trimmed.isEmpty() ? "(unnamed set)" : trimmed;
    }

    // =========================================================================
    // Transform
    // =========================================================================

    public String getPrefixToStrip() {
        return prefixToStrip == null ? "" : prefixToStrip;
    }

    public void setPrefixToStrip(String prefixToStrip) {
        this.prefixToStrip = prefixToStrip == null ? "" : prefixToStrip;
    }

    public String getReplacement() {
        return replacement == null ? "" : replacement;
    }

    public void setReplacement(String replacement) {
        this.replacement = replacement == null ? "" : replacement;
    }

    public String getLineTemplate() {
        return (lineTemplate == null || lineTemplate.isBlank()) ? DEFAULT_LINE_TEMPLATE : lineTemplate;
    }

    public void setLineTemplate(String lineTemplate) {
        this.lineTemplate = lineTemplate;
    }

    /**
     * The instruction line for one file: rewrite the path, then drop it into the template.
     *
     * <p>A template with no placeholder gets the path appended rather than dropped. Losing the
     * file name silently would produce an instruction that reads fine and means nothing.
     */
    public String renderReReadLine(String path) {
        String shown = rewritePath(path);
        String template = getLineTemplate();
        if (template.contains(PATH_PLACEHOLDER)) {
            return template.replace(PATH_PLACEHOLDER, shown);
        }
        return template + " " + shown;
    }

    /**
     * Apply the prefix rewrite alone. Matching ignores case and a trailing separator on the
     * configured prefix, these being Windows paths typed by hand.
     */
    public String rewritePath(String path) {
        if (path == null) {
            return "";
        }
        String prefix = trimTrailingSeparators(getPrefixToStrip());
        if (prefix.isEmpty() || path.length() < prefix.length()) {
            return path;
        }
        if (!path.regionMatches(true, 0, prefix, 0, prefix.length())) {
            return path;
        }
        return getReplacement() + path.substring(prefix.length());
    }

    private static String trimTrailingSeparators(String s) {
        int end = s.length();
        while (end > 0 && (s.charAt(end - 1) == '\\' || s.charAt(end - 1) == '/')) {
            end--;
        }
        return s.substring(0, end);
    }

    // =========================================================================
    // Files
    // =========================================================================

    public List<TrackedFileCfg> getFiles() {
        return files;
    }

    public boolean containsPath(String path) {
        for (TrackedFileCfg file : files) {
            if (file.getPath() != null && file.getPath().equalsIgnoreCase(path)) {
                return true;
            }
        }
        return false;
    }

    /** Add a path if it is not already here. Returns whether anything was added. */
    public boolean addPath(String path) {
        if (path == null || path.isBlank() || containsPath(path)) {
            return false;
        }
        files.add(new TrackedFileCfg(path));
        sortFiles();
        return true;
    }

    public void removePath(String path) {
        files.removeIf(file -> file.getPath() != null && file.getPath().equalsIgnoreCase(path));
    }

    public void sortFiles() {
        files.sort((a, b) -> PathOrder.comparePaths(a.getPath(), b.getPath()));
    }

    // =========================================================================
    // Copying
    // =========================================================================

    /**
     * Take everything except the id from another set. Used by the sets dialog, which edits copies
     * so that Cancel really cancels, and by a frame taking the dialog's result back.
     */
    public void copyContentFrom(FileSet other) {
        setName(other.getName());
        setPrefixToStrip(other.getPrefixToStrip());
        setReplacement(other.getReplacement());
        setLineTemplate(other.getLineTemplate());
        files = new ArrayList<>();
        for (TrackedFileCfg file : other.getFiles()) {
            files.add(new TrackedFileCfg(file.getPath()));
        }
    }

    /** Independent copy under a fresh id, for promoting a local set into the library. */
    public FileSet duplicateWithNewId() {
        FileSet copy = new FileSet(getName());
        copy.copyContentFrom(this);
        return copy;
    }

    @Override
    public String toString() {
        return getDisplayName();
    }
}
