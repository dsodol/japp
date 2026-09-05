package com.sodol.japp.shared;

import com.sodol.japp.core.App;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StyleRange;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.MenuItem;
import org.eclipse.swt.widgets.Shell;

import java.util.ArrayList;
import java.util.List;

/**
 * Dialog displaying messages excavated from a web chat conversation.
 * Shows human and assistant messages with visual distinction.
 * Supports filtering by role (all/mine/assistant's).
 *
 * <p>The assistant is named by the caller ({@code assistantLabel}, e.g. "Claude" or "ChatGPT"),
 * so the same dialog serves every site.
 */
public class ExcavatedMessagesDialog extends Dialog {

    /**
     * Represents a single message entry.
     */
    public static class MessageEntry {
        private final String role; // "human" or "assistant"
        private final String text;

        public MessageEntry(String role, String text) {
            this.role = role;
            this.text = text;
        }

        public String getRole() {
            return role;
        }

        public String getText() {
            return text;
        }

        public boolean isHuman() {
            return "human".equals(role);
        }
    }

    private static final int FILTER_ALL = 0;
    private static final int FILTER_HUMAN = 1;
    private static final int FILTER_ASSISTANT = 2;

    private final List<MessageEntry> messages;
    private final String assistantLabel;

    // UI components that need updating
    private StyledText messagesText;
    private Color humanColor;
    private Color assistantColor;
    private int currentFilter = FILTER_HUMAN;

    protected final App app;

    public App getApp() {
        return app;
    }

    public ExcavatedMessagesDialog(Shell parent, List<MessageEntry> messages, App app, String assistantLabel) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.messages = messages != null ? messages : new ArrayList<>();
        this.app = app;
        this.assistantLabel = assistantLabel;
    }

    /**
     * Open the excavated messages dialog.
     */
    public void open() {
        Shell parent = getParent();
        Display display = parent.getDisplay();
        Shell shell = new Shell(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        shell.setText("Excavated Messages (" + messages.size() + ")");
        shell.setLayout(new GridLayout(1, false));

        // Filter bar at top
        Composite filterBar = new Composite(shell, SWT.NONE);
        filterBar.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        filterBar.setLayout(new GridLayout(2, false));

        Label filterLabel = new Label(filterBar, SWT.NONE);
        filterLabel.setText("Show:");

        Combo filterCombo = new Combo(filterBar, SWT.DROP_DOWN | SWT.READ_ONLY);
        filterCombo.setItems("All", "My messages", assistantLabel + "'s messages");
        filterCombo.select(FILTER_HUMAN);

        // Messages text area
        messagesText = new StyledText(shell, SWT.MULTI | SWT.READ_ONLY | SWT.V_SCROLL | SWT.BORDER | SWT.WRAP);
        GridData textData = new GridData(SWT.FILL, SWT.FILL, true, true);
        textData.widthHint = 700;
        textData.heightHint = 500;
        messagesText.setLayoutData(textData);

        // Hide caret
        messagesText.setCaret(null);

        // Set monospace font
        Font monoFont = app.createFont(display, "Consolas", 10, SWT.NORMAL);
        messagesText.setFont(monoFont);
        messagesText.setBackground(display.getSystemColor(SWT.COLOR_WHITE));

        // Colors for role headers
        humanColor = new Color(display, 0, 100, 0); // Dark green
        assistantColor = new Color(display, 100, 0, 100); // Dark purple

        // Context menu with Copy
        Menu contextMenu = new Menu(messagesText);
        MenuItem copyItem = new MenuItem(contextMenu, SWT.PUSH);
        copyItem.setText("Copy\tCtrl+C");
        copyItem.addListener(SWT.Selection, e -> {
            String selection = messagesText.getSelectionText();
            if (selection == null || selection.isEmpty()) {
                selection = messagesText.getText();
            }
            org.eclipse.swt.dnd.Clipboard clipboard = new org.eclipse.swt.dnd.Clipboard(display);
            org.eclipse.swt.dnd.TextTransfer textTransfer = org.eclipse.swt.dnd.TextTransfer.getInstance();
            clipboard.setContents(new Object[]{selection}, new org.eclipse.swt.dnd.Transfer[]{textTransfer});
            clipboard.dispose();
        });
        messagesText.setMenu(contextMenu);

        // Initial content
        updateContent();

        // Filter change listener
        filterCombo.addListener(SWT.Selection, e -> {
            currentFilter = filterCombo.getSelectionIndex();
            updateContent();
        });

        // Button area
        Composite buttonComp = new Composite(shell, SWT.NONE);
        buttonComp.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, false, false));
        buttonComp.setLayout(new GridLayout(2, false));

        // Copy button
        Button copyButton = new Button(buttonComp, SWT.PUSH);
        copyButton.setText("Copy All");
        GridData copyData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        copyData.widthHint = 80;
        copyButton.setLayoutData(copyData);
        copyButton.addListener(SWT.Selection, e -> {
            // Copy plain text to clipboard
            org.eclipse.swt.dnd.Clipboard clipboard = new org.eclipse.swt.dnd.Clipboard(display);
            org.eclipse.swt.dnd.TextTransfer textTransfer = org.eclipse.swt.dnd.TextTransfer.getInstance();
            clipboard.setContents(new Object[]{messagesText.getText()}, new org.eclipse.swt.dnd.Transfer[]{textTransfer});
            clipboard.dispose();
        });

        // Close button
        Button closeButton = new Button(buttonComp, SWT.PUSH);
        closeButton.setText("Close");
        GridData closeData = new GridData(SWT.RIGHT, SWT.CENTER, false, false);
        closeData.widthHint = 80;
        closeButton.setLayoutData(closeData);
        closeButton.addListener(SWT.Selection, e -> shell.close());

        shell.setDefaultButton(closeButton);

        // Dispose resources on close
        shell.addDisposeListener(e -> {
            if (monoFont != null && !monoFont.isDisposed()) {
                monoFont.dispose();
            }
            if (humanColor != null && !humanColor.isDisposed()) {
                humanColor.dispose();
            }
            if (assistantColor != null && !assistantColor.isDisposed()) {
                assistantColor.dispose();
            }
        });

        // Size and center on parent
        shell.pack();
        shell.setMinimumSize(500, 400);

        Rectangle parentBounds = parent.getBounds();
        Rectangle shellBounds = shell.getBounds();
        int x = parentBounds.x + (parentBounds.width - shellBounds.width) / 2;
        int y = parentBounds.y + (parentBounds.height - shellBounds.height) / 2;
        shell.setLocation(x, y);

        // Open and run event loop
        shell.open();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
    }

    /**
     * Update the text content based on current filter.
     */
    private void updateContent() {
        StringBuilder sb = new StringBuilder();
        List<StyleRange> styleRanges = new ArrayList<>();

        // Filter messages
        List<MessageEntry> filtered = new ArrayList<>();
        for (MessageEntry entry : messages) {
            boolean include = switch (currentFilter) {
                case FILTER_HUMAN -> true; // Show all, but redact the assistant
                case FILTER_ASSISTANT -> !entry.isHuman();
                default -> true; // FILTER_ALL
            };
            if (include) {
                filtered.add(entry);
            }
        }

        if (filtered.isEmpty()) {
            sb.append("No messages found");
            if (currentFilter != FILTER_ALL) {
                sb.append(" for selected filter");
            }
            sb.append(".");
        } else {
            for (int i = 0; i < filtered.size(); i++) {
                MessageEntry entry = filtered.get(i);

                if (i > 0) {
                    sb.append("\n\n---\n\n");
                }

                // Role header with styling
                int headerStart = sb.length();
                String header = entry.isHuman() ? "Human:" : assistantLabel + ":";
                sb.append(header);
                int headerEnd = sb.length();

                StyleRange headerStyle = new StyleRange();
                headerStyle.start = headerStart;
                headerStyle.length = headerEnd - headerStart;
                headerStyle.fontStyle = SWT.BOLD;
                headerStyle.foreground = entry.isHuman() ? humanColor : assistantColor;
                styleRanges.add(headerStyle);

                sb.append("\n");

                // Redact assistant messages when "My messages" filter is active
                String text = entry.getText();
                if (currentFilter == FILTER_HUMAN && !entry.isHuman()) {
                    text = redactText(text);
                }
                sb.append(text);
            }
        }

        messagesText.setText(sb.toString());

        // Apply style ranges
        for (StyleRange range : styleRanges) {
            messagesText.setStyleRange(range);
        }
    }

    /**
     * Redact text to first ~160 chars + "..." + last ~160 chars.
     */
    private String redactText(String text) {
        if (text == null || text.length() <= 350) {
            return text; // Short enough, no need to redact
        }

        // Take first 160 and last 160 chars
        String first = text.substring(0, 160).trim();
        String last = text.substring(text.length() - 160).trim();

        return first + "\n...\n" + last;
    }
}
