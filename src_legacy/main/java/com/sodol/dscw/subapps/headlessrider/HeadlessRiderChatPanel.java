package com.sodol.dscw.subapps.headlessrider;

// FrameInstanceSettings removed
import com.sodol.dscw.subapps.headlessrider.engine.UserQuestion;
import org.eclipse.swt.SWT;
import org.eclipse.swt.browser.Browser;
import org.eclipse.swt.browser.BrowserFunction;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

/**
 * Browser-based chat panel for HeadlessRider.
 * Displays messages with HTML/CSS styling, collapsible long content,
 * and session boundaries.
 */
public class HeadlessRiderChatPanel extends Composite {
    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm:ss.SSS")
            .withZone(ZoneId.systemDefault());
    private static final DateTimeFormatter DATE_TIME_FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
            .withZone(ZoneId.systemDefault());

    /** Threshold for collapsing long messages (characters). */
    private static final int COLLAPSE_THRESHOLD = 500;

    private Browser browser;
    private final List<Object> items = new ArrayList<>();  // ChatMessage or SessionBoundary

    /** Internal marker for session boundaries. */
    private record SessionBoundary(String label, long timestamp) {}

    /** Internal marker for pending questions. */
    private record PendingQuestion(UserQuestion question) {}

    /** Listener for question answers. */
    public interface QuestionAnswerListener {
        void onQuestionAnswered(String toolUseId, List<String> selectedLabels);
    }

    private QuestionAnswerListener questionAnswerListener;
    private UserQuestion pendingQuestion;

    public HeadlessRiderChatPanel(Composite parent) {
        super(parent, SWT.NONE);
        setLayout(new FillLayout());
        browser = new Browser(this, SWT.EDGE);

        // Register JavaScript callback for question answers
        new BrowserFunction(browser, "submitQuestionAnswer") {
            @Override
            public Object function(Object[] arguments) {
                if (arguments.length > 0 && pendingQuestion != null) {
                    String selectedLabel = arguments[0].toString();
                    List<String> selection = List.of(selectedLabel);
                    String toolUseId = pendingQuestion.toolUseId();
                    pendingQuestion = null;

                    if (questionAnswerListener != null) {
                        getDisplay().asyncExec(() -> {
                            questionAnswerListener.onQuestionAnswered(toolUseId, selection);
                        });
                    }
                }
                return null;
            }
        };

        render();
    }

    /**
     * Set listener for question answers.
     */
    public void setQuestionAnswerListener(QuestionAnswerListener listener) {
        this.questionAnswerListener = listener;
    }

    /**
     * Show a question with radio button options in the chat.
     */
    public void showQuestion(UserQuestion question) {
        this.pendingQuestion = question;
        items.add(new PendingQuestion(question));
        render();
    }

    /**
     * Add a chat message and re-render.
     */
    public void addMessage(ChatMessage msg) {
        items.add(msg);
        render();
    }

    /**
     * Add a session boundary marker (e.g., "Session started", "Session ended").
     */
    public void addSessionBoundary(String label, long timestamp) {
        items.add(new SessionBoundary(label, timestamp));
        render();
    }

    /**
     * Clear all messages and session boundaries.
     */
    public void clear() {
        items.clear();
        render();
    }

    /**
     * Re-render with current font settings.
     * Call this when font settings change.
     */
    public void refresh() {
        render();
    }

    /**
     * Get all chat messages (excludes session boundaries).
     */
    public List<ChatMessage> getMessages() {
        List<ChatMessage> msgs = new ArrayList<>();
        for (Object item : items) {
            if (item instanceof ChatMessage cm) {
                msgs.add(cm);
            }
        }
        return msgs;
    }

    /**
     * Render the full chat HTML.
     */
    private void render() {
        if (browser == null || browser.isDisposed()) return;

        StringBuilder html = new StringBuilder();
        html.append("<!DOCTYPE html><html><head><style>\n");
        html.append(getCSS());
        html.append("</style></head><body>\n");

        if (items.isEmpty()) {
            html.append("<div class='placeholder'>Chat messages will appear here.</div>\n");
        } else {
            for (Object item : items) {
                if (item instanceof ChatMessage msg) {
                    html.append(renderMessage(msg));
                } else if (item instanceof SessionBoundary sb) {
                    html.append(renderSessionBoundary(sb));
                } else if (item instanceof PendingQuestion pq) {
                    html.append(renderQuestion(pq.question()));
                }
            }
        }

        html.append("<script>window.scrollTo(0, document.body.scrollHeight);</script>\n");
        html.append("</body></html>");

        browser.setText(html.toString());
    }

    /**
     * Get CSS with configurable font from settings (using defaults since persistence removed).
     */
    private String getCSS() {
        // Using defaults since persistence removed
        String fontFamily = "Segoe UI";
        int fontSize = 12;
        String fontWeight = "normal";
        String fontStyle = "normal";

        return """
            body {
                font-family: '%s', 'Segoe UI', sans-serif;
                font-size: %dpt;
                font-weight: %s;
                font-style: %s;
                margin: 8px;
                background: #ffffff;
            }
            .placeholder {
                color: #888;
                text-align: center;
                padding: 20px;
            }
            .message {
                margin-bottom: 12px;
                padding: 10px;
                border-radius: 8px;
            }
            .user {
                background: #f5f5f5;
                margin-left: 8%%;
            }
            .assistant {
                background: #ffffff;
                border: 1px solid #e0e0e0;
                margin-right: 8%%;
            }
            .system {
                background: #fff8e1;
            }
            .error {
                background: #ffebee;
            }
            .header {
                display: flex;
                justify-content: space-between;
                margin-bottom: 6px;
            }
            .role {
                font-weight: bold;
            }
            .timestamp {
                color: #888;
                font-size: 0.85em;
            }
            .content {
                white-space: pre-wrap;
                word-wrap: break-word;
            }
            .session-boundary {
                text-align: center;
                color: #888;
                padding: 8px;
                background: #f0f0f0;
                margin: 12px 0;
                border-radius: 4px;
            }
            details {
                margin-top: 4px;
            }
            summary {
                cursor: pointer;
                color: #666;
                font-size: 0.9em;
            }
            summary:hover {
                color: #333;
            }
            .question {
                background: #e3f2fd;
                border: 2px solid #2196f3;
            }
            .question-header {
                font-weight: bold;
                color: #1565c0;
                margin-bottom: 8px;
            }
            .question-text {
                margin-bottom: 12px;
            }
            .option {
                display: block;
                padding: 8px 12px;
                margin: 4px 0;
                background: white;
                border: 1px solid #ddd;
                border-radius: 4px;
                cursor: pointer;
            }
            .option:hover {
                background: #f5f5f5;
                border-color: #2196f3;
            }
            .option input[type="radio"] {
                margin-right: 8px;
            }
            .option-label {
                font-weight: 500;
            }
            .option-desc {
                color: #666;
                font-size: 0.9em;
                margin-left: 24px;
            }
            .submit-btn {
                margin-top: 12px;
                padding: 8px 24px;
                background: #2196f3;
                color: white;
                border: none;
                border-radius: 4px;
                cursor: pointer;
                font-size: 1em;
            }
            .submit-btn:hover {
                background: #1976d2;
            }
            """.formatted(fontFamily, fontSize, fontWeight, fontStyle);
    }

    /**
     * Render a single chat message to HTML.
     */
    private String renderMessage(ChatMessage msg) {
        StringBuilder sb = new StringBuilder();

        String cssClass = switch (msg.role()) {
            case USER -> "user";
            case ASSISTANT -> "assistant";
            case SYSTEM -> msg.type() == ChatMessage.MessageType.ERROR ? "error" : "system";
        };

        String roleText = switch (msg.role()) {
            case USER -> "You";
            case ASSISTANT -> "Claude";
            case SYSTEM -> msg.type() == ChatMessage.MessageType.ERROR ? "Error" : "System";
        };

        sb.append("<div class='message ").append(cssClass).append("'>\n");
        sb.append("  <div class='header'>\n");
        sb.append("    <span class='role'>").append(roleText).append("</span>\n");
        sb.append("    <span class='timestamp'>").append(TIME_FMT.format(msg.timestamp())).append("</span>\n");
        sb.append("  </div>\n");

        String content = escapeHtml(msg.content());

        // Collapse long messages
        if (content.length() > COLLAPSE_THRESHOLD) {
            sb.append("  <details open>\n");
            sb.append("    <summary>").append(content.length()).append(" characters</summary>\n");
            sb.append("    <div class='content'>").append(content).append("</div>\n");
            sb.append("  </details>\n");
        } else {
            sb.append("  <div class='content'>").append(content).append("</div>\n");
        }

        sb.append("</div>\n");
        return sb.toString();
    }

    /**
     * Render a session boundary marker to HTML.
     */
    private String renderSessionBoundary(SessionBoundary sb) {
        String dateTime = DATE_TIME_FMT.format(Instant.ofEpochMilli(sb.timestamp()));
        return "<div class='session-boundary'>─── " + escapeHtml(sb.label()) + " (" + dateTime + ") ───</div>\n";
    }

    /**
     * Render a question with radio button options.
     */
    private String renderQuestion(UserQuestion question) {
        StringBuilder sb = new StringBuilder();

        sb.append("<div class='message question'>\n");

        // Header
        if (question.header() != null && !question.header().isEmpty()) {
            sb.append("  <div class='question-header'>").append(escapeHtml(question.header())).append("</div>\n");
        }

        // Question text
        sb.append("  <div class='question-text'>").append(escapeHtml(question.question())).append("</div>\n");

        // Options as radio buttons
        sb.append("  <form id='questionForm'>\n");
        int idx = 0;
        for (UserQuestion.Option opt : question.options()) {
            sb.append("    <label class='option'>\n");
            sb.append("      <input type='radio' name='answer' value='").append(escapeHtml(opt.label())).append("'");
            if (idx == 0) sb.append(" checked");
            sb.append(">\n");
            sb.append("      <span class='option-label'>").append(escapeHtml(opt.label())).append("</span>\n");
            if (opt.description() != null && !opt.description().isEmpty()) {
                sb.append("      <div class='option-desc'>").append(escapeHtml(opt.description())).append("</div>\n");
            }
            sb.append("    </label>\n");
            idx++;
        }
        sb.append("  </form>\n");

        // Submit button
        sb.append("  <button class='submit-btn' onclick='submitAnswer()'>Submit</button>\n");

        // JavaScript for submit
        sb.append("  <script>\n");
        sb.append("    function submitAnswer() {\n");
        sb.append("      var form = document.getElementById('questionForm');\n");
        sb.append("      var selected = form.querySelector('input[name=\"answer\"]:checked');\n");
        sb.append("      if (selected) {\n");
        sb.append("        submitQuestionAnswer(selected.value);\n");
        sb.append("      }\n");
        sb.append("    }\n");
        sb.append("  </script>\n");

        sb.append("</div>\n");
        return sb.toString();
    }

    /**
     * Escape HTML special characters.
     */
    private String escapeHtml(String text) {
        if (text == null) return "";
        return text
            .replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")
            .replace("\"", "&quot;");
    }
}
