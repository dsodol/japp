package com.sodol.dscw.subapps.defaultsubapp;

import com.sodol.dscw.FrameId;
import com.sodol.dscw.FrameState;
import com.sodol.dscw.PanelName;
import com.sodol.dscw.SingletonFrame;
import com.sodol.dscw.Subapp;
import com.sodol.dscw.settings2.AppSettings2;
import com.sodol.dscw.shared.Blurb;
import com.sodol.dscw.shared.BlurbDialog;
import com.sodol.dscw.shared.BlurbStore;
import com.sodol.dscw.shared.ChatInputArea;
import com.sodol.dscw.subapps.claude.ExcavatedMessagesDialog;
import com.sodol.dscw.subapps.claude.HistoryDialog;
import com.sodol.dscw.subapps.defaultsubapp.snippets.SnippetsFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import com.sodol.dscw.swt.DS_SashForm;
import org.eclipse.swt.graphics.Font;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.custom.StyledText;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Test frame for developing and testing generic chat input functionality.
 *
 * Layout: SashForm (vertical)
 * - Top: Browser-based simulated chat display
 * - Bottom: ChatInputArea component
 */
public class TestChatInputFrame extends SingletonFrame {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private TestChatInputFrameSettings settings;

    // Random words for simulated responses
    private static final String[] RANDOM_WORDS = {
        "the", "quick", "brown", "fox", "jumps", "over", "lazy", "dog",
        "coding", "software", "development", "testing", "input", "chat",
        "message", "response", "interface", "widget", "button", "text",
        "simple", "complex", "data", "stream", "process", "function",
        "method", "class", "object", "variable", "constant", "array"
    };

    // Data structures
    private final List<HistoryDialog.HistoryEntry> history = new ArrayList<>();
    private final List<ExcavatedMessagesDialog.MessageEntry> messages = new ArrayList<>();
    private final List<ChatEntry> chatEntries = new ArrayList<>();
    private final Random random = new Random();

    // UI components
    private DS_SashForm sashForm;
    private Browser chatBrowser;
    private ChatInputArea chatInputArea;

    private record ChatEntry(String role, String text) {}

    public TestChatInputFrame(Subapp owner) {
        super(owner);
    }

    @Override
    public FrameId getId() {
        return FrameId.of(DefaultSubapp.class, TestChatInputFrame.class, "singleton");
    }

    @Override
    public String getTitle() {
        return "Test Chat Input";
    }

    @Override
    public PanelName getDefaultPanel() {
        return PanelName.CENTER_LEFT;
    }

    @Override
    public void createContent() {
        settings = AppSettings2.load(new TestChatInputFrameSettings());

        setLayout(new FillLayout());

        // Main vertical SashForm (DS_SashForm has visible, draggable divider)
        sashForm = new DS_SashForm(this, SWT.VERTICAL);

        // Top: Chat display (Browser)
        chatBrowser = new Browser(sashForm, SWT.NONE);

        // Bottom: Input area
        chatInputArea = new ChatInputArea(sashForm, SWT.NONE, this.getApp());
        chatInputArea.setSendListener(this::sendMessage);
        chatInputArea.setHistoryButtonListener(e -> showHistory());
        chatInputArea.setBlurbButtonListener(e -> showBlurbs());
        chatInputArea.setExcavateButtonListener(e -> excavateMessages());

        // Register as snippet target when input gains focus
        chatInputArea.getInputText().addListener(SWT.FocusIn, e -> {
            SnippetsFrame.registerSnippetTarget(this);
        });

        // Set splitter weight from settings
        sashForm.setWeights(new int[]{settings.getChatWeight(), settings.getInputWeight()});

        // Initial chat display
        updateChatDisplay();

        log.info("TestChatInputFrame created");
    }

    @Override
    public void onChatInputFontChanged(Font font) {
        if (chatInputArea != null) {
            chatInputArea.applyFont(font);
        }
    }

    @Override
    public void saveInnerUISettings() {
        // Copy current sash weights to settings
        if (sashForm != null && !sashForm.isDisposed()) {
            int[] weights = sashForm.getWeights();
            if (weights.length == 2) {
                settings.setChatWeight(weights[0]);
                settings.setInputWeight(weights[1]);
            }
        }
        AppSettings2.save(settings);
    }

    // =========================================================================
    // Actions
    // =========================================================================

    private void sendMessage() {
        String text = chatInputArea.getText().trim();
        if (text.isEmpty()) return;

        // Add to history
        history.add(new HistoryDialog.HistoryEntry(text));

        // Add human message to chat
        chatEntries.add(new ChatEntry("human", text));
        messages.add(new ExcavatedMessagesDialog.MessageEntry("human", text));

        // Generate simulated response
        String response = generateRandomResponse();
        chatEntries.add(new ChatEntry("assistant", response));
        messages.add(new ExcavatedMessagesDialog.MessageEntry("assistant", response));

        // Update display
        updateChatDisplay();

        // Clear input
        chatInputArea.clearAndFocus();

        log.trace("Sent message ({} chars), generated response ({} chars)", text.length(), response.length());
    }

    private String generateRandomResponse() {
        int wordCount = 5 + random.nextInt(20);
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < wordCount; i++) {
            if (i > 0) sb.append(" ");
            sb.append(RANDOM_WORDS[random.nextInt(RANDOM_WORDS.length)]);
        }
        // Capitalize first letter and add period
        if (!sb.isEmpty()) {
            sb.setCharAt(0, Character.toUpperCase(sb.charAt(0)));
            sb.append(".");
        }
        return sb.toString();
    }

    private void showHistory() {
        HistoryDialog dialog = new HistoryDialog(sashForm.getShell(), getApp(), history);
        dialog.open();
    }

    private void showBlurbs() {
        // Check if there's selected text - auto-add as blurb first
        StyledText inputText = chatInputArea.getInputText();
        String selectedText = inputText.getSelectionText();
        if (selectedText != null && !selectedText.isEmpty()) {
            BlurbStore store = new BlurbStore(getApp());
            List<Blurb> blurbs = new ArrayList<>(store.load());
            Blurb newBlurb = new Blurb(selectedText);
            blurbs.add(newBlurb);
            store.save(blurbs);
            log.info("Auto-added blurb from selection ({} chars)", selectedText.length());
        }

        // Get button's screen location for dialog positioning
        org.eclipse.swt.graphics.Point buttonLoc = chatInputArea.getBlurbButton().toDisplay(0, 0);

        // Open dialog
        BlurbDialog dialog = new BlurbDialog(sashForm.getShell(), buttonLoc, getApp());
        String content = dialog.open();
        if (content != null) {
            chatInputArea.insertAtCaret(content);
            log.debug("Inserted blurb ({} chars)", content.length());
        }
    }

    private void excavateMessages() {
        ExcavatedMessagesDialog dialog = new ExcavatedMessagesDialog(sashForm.getShell(), messages, getApp());
        dialog.open();
    }

    // =========================================================================
    // Chat Display
    // =========================================================================

    private void updateChatDisplay() {
        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><style>");
        html.append(getChatCSS());
        html.append("</style></head><body>");

        if (chatEntries.isEmpty()) {
            html.append("<div class=\"empty\">No messages yet. Type something below and click Send.</div>");
        } else {
            for (ChatEntry entry : chatEntries) {
                String cssClass = "human".equals(entry.role()) ? "human" : "assistant";
                String label = "human".equals(entry.role()) ? "You" : "Assistant";
                html.append("<div class=\"message ").append(cssClass).append("\">");
                html.append("<div class=\"role\">").append(escapeHtml(label)).append("</div>");
                html.append("<div class=\"content\">").append(escapeHtml(entry.text())).append("</div>");
                html.append("</div>");
            }
        }

        html.append("<script>window.scrollTo(0, document.body.scrollHeight);</script>");
        html.append("</body></html>");

        chatBrowser.setText(html.toString());
    }

    private String getChatCSS() {
        return """
            body {
                font-family: 'Segoe UI', sans-serif;
                font-size: 14px;
                margin: 0;
                padding: 10px;
                background: #f5f5f5;
            }
            .empty {
                color: #888;
                text-align: center;
                padding: 40px;
                font-style: italic;
            }
            .message {
                margin-bottom: 12px;
                padding: 10px 14px;
                border-radius: 8px;
                max-width: 85%;
            }
            .human {
                background: #e3f2fd;
                border: 1px solid #90caf9;
                margin-left: auto;
            }
            .assistant {
                background: #ffffff;
                border: 1px solid #e0e0e0;
            }
            .role {
                font-size: 11px;
                font-weight: bold;
                color: #666;
                margin-bottom: 4px;
            }
            .content {
                white-space: pre-wrap;
                word-wrap: break-word;
            }
            """;
    }

    private String escapeHtml(String text) {
        if (text == null) return "";
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;")
            .replace("\n", "<br>");
    }

    // =========================================================================
    // Snippet Support
    // =========================================================================

    @Override
    public boolean acceptsSnippets() {
        return true;
    }

    @Override
    public void insertSnippet(String text) {
        if (chatInputArea != null) {
            chatInputArea.insertAtCaret(text);
            log.debug("Inserted snippet ({} chars)", text.length());
        }
    }

    @Override
    public void onFrameStateChanged(FrameState oldState, FrameState newState) {
        if (oldState == FrameState.ROUTED_VISIBLE) {
            // Unregister as snippet target when frame is deactivated
            if (SnippetsFrame.getSnippetTarget() == this) {
                SnippetsFrame.registerSnippetTarget(null);
            }
        }
    }
}
