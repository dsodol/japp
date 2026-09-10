package com.sodol.japp.subapps.default_subapp;

import com.sodol.japp.core.DSPanel;
import com.sodol.japp.core.FrameState;
import com.sodol.japp.core.PanelName;
import com.sodol.japp.core.SingletonFrame;
import com.sodol.japp.core.Subapp;
import com.sodol.japp.subapps.default_subapp.token_counter.ClaudeTokenCounter;
import com.sodol.japp.subapps.default_subapp.token_counter.TokenCountColumn;
import com.sodol.japp.subapps.default_subapp.token_counter.TokenCountNode;
import com.sodol.japp.subapps.default_subapp.token_counter.TokenCountTreeModel;
import com.sodol.japp.ui.dstree.DSTree;
import com.sodol.japp.ui.dstree.DSTreeColumn;
import com.sodol.japp.ui.dstree.DSTreeColumnType;
import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.lang.invoke.MethodHandles;
import java.nio.file.Files;
import java.nio.file.Path;
import java.text.NumberFormat;
import java.util.Set;
import java.util.stream.Stream;

/**
 * Singleton frame for counting tokens in files using Claude API.
 * Shows results in a tree with file/directory hierarchy and token counts.
 */
public class TokenCounterFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final NumberFormat NUMBER_FORMAT = NumberFormat.getIntegerInstance();

    private static final Set<String> TEXT_EXTENSIONS = Set.of(
            ".java", ".txt", ".md", ".json", ".xml", ".html", ".css", ".js", ".ts",
            ".py", ".c", ".h", ".cpp", ".hpp", ".yaml", ".yml", ".properties",
            ".gradle", ".bat", ".sh", ".sql", ".ini", ".cfg", ".conf", ".toml",
            ".kt", ".rs", ".go", ".rb", ".php", ".swift", ".scala", ".groovy",
            ".dsml", ".ldsml", ".elog"
    );

    protected DSTree<TokenCountNode> tree;
    protected TokenCountTreeModel treeModel;
    protected Label totalLabel;
    protected Button stopButton;

    protected ClaudeTokenCounter tokenCounter;
    protected boolean apiKeyLoaded;
    protected Thread countingThread;
    protected volatile boolean cancelled;

    public TokenCounterFrame(Subapp owner) {
        super(owner);
        tokenCounter = new ClaudeTokenCounter();
        createContent();
    }

    @Override
    public String getTitle() {
        return "Token Counter";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.STAGING;
    }

    @Override
    public void createContent() {
        setLayout(new GridLayout(1, false));

        createToolbar();
        createTree();
    }

    @Override
    protected void moveTo(DSPanel newPanel) {
        super.moveTo(newPanel);
        if (newPanel.getName() != PanelName.STAGING) {
            ensureApiKeyLoaded();
        }
    }

    /** The key file is read on first show, not at construction; the frame starts hidden. */
    private void ensureApiKeyLoaded() {
        if (apiKeyLoaded) return;
        apiKeyLoaded = true;
        Path keyDir = Path.of(getApp().getPerMachineStoragePathDir());
        if (!tokenCounter.loadApiKey(keyDir)) {
            totalLabel.setText("No API key (~/.japp/.claude_api_key)");
        }
    }

    private void createToolbar() {
        Composite toolbar = new Composite(this, SWT.NONE);
        toolbar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        toolbar.setLayout(new GridLayout(4, false));

        Button clearButton = new Button(toolbar, SWT.PUSH);
        clearButton.setText("Clear");
        clearButton.addListener(SWT.Selection, e -> clear());

        stopButton = new Button(toolbar, SWT.PUSH);
        stopButton.setText("Stop");
        stopButton.setEnabled(false);
        stopButton.addListener(SWT.Selection, e -> cancelCounting());

        Label spacer = new Label(toolbar, SWT.NONE);
        spacer.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));

        totalLabel = new Label(toolbar, SWT.NONE);
        totalLabel.setText("Total: 0");
        GridData totalGd = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        totalGd.widthHint = 150;
        totalLabel.setLayoutData(totalGd);
    }

    private void createTree() {
        tree = new DSTree<>(this, SWT.BORDER | SWT.MULTI);
        tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));

        tree.addColumn(new DSTreeColumn(TokenCountColumn.NAME, "Name", DSTreeColumnType.TREE, 300)
                .editable(false));
        tree.addColumn(new DSTreeColumn(TokenCountColumn.TOKENS, "Tokens", DSTreeColumnType.TEXT, 100)
                .editable(false));

        treeModel = new TokenCountTreeModel();
        tree.setModel(treeModel);
    }

    /**
     * Public API: Count tokens for the given path.
     * Shows the frame and starts counting.
     */
    public void countTokens(Path path) {
        if (path == null) {
            log.debug("countTokens called with null path; ignoring");
            return;
        }

        log.debug("countTokens requested for: {}", path);

        // Show frame if hidden
        if (getFrameState() == FrameState.STAGING) {
            log.debug("Frame is in STAGING; routing to RIGHT_UPPER");
            getApp().route(this, PanelName.RIGHT_UPPER);
        }
        getApp().activate(this);

        // Cancel any existing count
        cancelCounting();

        // Check API key
        ensureApiKeyLoaded();
        if (!tokenCounter.hasApiKey()) {
            log.debug("No API key available; aborting count for: {}", path);
            totalLabel.setText("No API key");
            return;
        }

        // Start counting
        startCounting(path);
    }

    private void startCounting(Path path) {
        log.info("Starting token count for: {}", path);

        // Build tree structure
        TokenCountNode root = buildNodeTree(path);
        treeModel.setRoot(root);
        tree.refresh();

        cancelled = false;
        stopButton.setEnabled(true);
        totalLabel.setText("Counting...");

        countingThread = new Thread(() -> countTokensInBackground(root), "TokenCounter");
        countingThread.setDaemon(true);
        countingThread.start();
    }

    private TokenCountNode buildNodeTree(Path path) {
        TokenCountNode node = new TokenCountNode(path);

        if (node.isDirectory()) {
            try (Stream<Path> children = Files.list(path)) {
                children.sorted()
                        .forEach(childPath -> {
                            TokenCountNode child = buildNodeTree(childPath);
                            node.addChild(child);
                        });
            } catch (IOException e) {
                log.error("Failed to list directory: {}", path, e);
                node.setTokenCount(TokenCountNode.COUNT_ERROR);
                node.setErrorMessage("Cannot read");
            }
        }

        return node;
    }

    private void countTokensInBackground(TokenCountNode root) {
        countNodeRecursively(root);

        Display display = getDisplay();
        if (display != null && !display.isDisposed()) {
            display.asyncExec(this::onCountingComplete);
        }
    }

    private void countNodeRecursively(TokenCountNode node) {
        if (cancelled) {
            return;
        }

        if (node.isDirectory()) {
            for (TokenCountNode child : node.getChildren()) {
                if (cancelled) {
                    return;
                }
                countNodeRecursively(child);
            }
        } else {
            countFileNode(node);
        }
    }

    private void countFileNode(TokenCountNode node) {
        Path path = node.getPath();

        // Check if text file
        if (!isTextFile(path)) {
            log.debug("Skipping non-text file (extension not in TEXT_EXTENSIONS): {}", path);
            node.setTokenCount(TokenCountNode.COUNT_BINARY);
            refreshNodeOnUI(node);
            return;
        }

        // Read file content
        String content;
        try {
            content = Files.readString(path);
        } catch (IOException e) {
            log.error("Failed to read file: {}", path, e);
            node.setTokenCount(TokenCountNode.COUNT_ERROR);
            node.setErrorMessage("Read error");
            refreshNodeOnUI(node);
            return;
        }

        // Count tokens via API
        ClaudeTokenCounter.CountResult result = tokenCounter.countTokens(content);
        if (result.isSuccess()) {
            log.debug("Counted {} tokens for file: {}", result.tokenCount(), path);
            node.setTokenCount(result.tokenCount());
        } else {
            log.error("Failed to count tokens for file: {} - {}", path, result.error());
            node.setTokenCount(TokenCountNode.COUNT_ERROR);
            node.setErrorMessage(result.error());
        }

        refreshNodeOnUI(node);
    }

    private boolean isTextFile(Path path) {
        String name = path.getFileName().toString().toLowerCase();
        int dot = name.lastIndexOf('.');
        if (dot < 0) {
            return false;
        }
        String ext = name.substring(dot);
        return TEXT_EXTENSIONS.contains(ext);
    }

    private void refreshNodeOnUI(TokenCountNode node) {
        Display display = getDisplay();
        if (display == null || display.isDisposed()) {
            return;
        }

        display.asyncExec(() -> {
            if (tree.isDisposed()) {
                return;
            }
            tree.refresh();
            updateTotal();
        });
    }

    private void updateTotal() {
        if (treeModel.getRoots().isEmpty()) {
            totalLabel.setText("Total: 0");
            return;
        }

        TokenCountNode root = treeModel.getRoots().get(0);
        int total = root.getAggregatedCount();
        totalLabel.setText("Total: " + NUMBER_FORMAT.format(total));
    }

    private void onCountingComplete() {
        stopButton.setEnabled(false);
        if (!cancelled) {
            log.info("Token counting complete");
        }
        updateTotal();
    }

    private void cancelCounting() {
        if (countingThread != null && countingThread.isAlive()) {
            cancelled = true;
            countingThread.interrupt();
            try {
                countingThread.join(1000);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            log.info("Token counting cancelled");
        }
        stopButton.setEnabled(false);
    }

    private void clear() {
        cancelCounting();
        treeModel.clear();
        tree.refresh();
        totalLabel.setText("Total: 0");
    }

    @Override
    public void dispose() {
        cancelCounting();
        super.dispose();
    }
}
