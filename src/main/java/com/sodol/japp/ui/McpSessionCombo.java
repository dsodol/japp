package com.sodol.japp.ui;

import com.sodol.japp.core.App;
import com.sodol.japp.core.McpSessionProvider;
import com.sodol.japp.core.McpSessions;
import org.eclipse.swt.SWT;
import org.eclipse.swt.widgets.Combo;
import org.eclipse.swt.widgets.Composite;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;
import java.util.List;
import java.util.function.Consumer;

/**
 * A read-only combo of the application's open MCP sessions ({@link McpSessions#list}) for a frame that
 * sends text to one of them. The first item is a placeholder: "Choose MCP session..." or, when the
 * remembered id has no open session, "Selected session unavailable", so the frame's persisted choice is
 * shown as missing rather than silently dropped. The items are the sessions' labels with the short id in
 * brackets, as the Elog editor shows them.
 *
 * <p>The frame persists one string, the session id: {@link #getSelectedId()} after a choice,
 * {@link #setSelectedId} on load. {@link #refresh()} re-reads the providers and refills the items only when
 * the list changed, so it is cheap to call often: when the frame becomes visible, on a right-click, from
 * a timer.
 */
public final class McpSessionCombo {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final String CHOOSE = "Choose MCP session...";
    private static final String UNAVAILABLE = "Selected session unavailable";

    private final App app;
    private final Combo combo;
    private final Consumer<String> onChosen;
    private List<McpSessionProvider.Session> sessions = List.of();
    private String selectedId;

    /** {@code onChosen} receives the new id, or null when the placeholder was chosen; may be null. */
    public McpSessionCombo(Composite parent, App app, Consumer<String> onChosen) {
        this.app = app;
        this.onChosen = onChosen;
        combo = new Combo(parent, SWT.DROP_DOWN | SWT.READ_ONLY);
        combo.setVisibleItemCount(12);
        combo.addListener(SWT.Selection, e -> chosen());
        refresh();
    }

    public Combo getControl() { return combo; }

    /** The id of the chosen session, or null; what the frame persists. */
    public String getSelectedId() { return selectedId; }

    /** The id the frame remembered; shown as unavailable until a provider lists it again. */
    public void setSelectedId(String id) {
        selectedId = id == null || id.isEmpty() ? null : id;
        sessions = List.of();   // force the items to be rebuilt with the new placeholder
        refresh();
    }

    /** True when the chosen session is open now. */
    public boolean isSelectedAvailable() {
        return indexOf(selectedId) >= 0;
    }

    /** The chosen session, or null when none is chosen or it is not open now. */
    public McpSessionProvider.Session getSelected() {
        int i = indexOf(selectedId);
        return i >= 0 ? sessions.get(i) : null;
    }

    /** Re-read the providers; refill the items only when the sessions changed. */
    public void refresh() {
        if (combo.isDisposed()) return;
        List<McpSessionProvider.Session> current = McpSessions.list(app);
        if (current.equals(sessions) && combo.getItemCount() > 0) return;
        sessions = List.copyOf(current);
        combo.removeAll();
        combo.add(selectedId != null && indexOf(selectedId) < 0 ? UNAVAILABLE : CHOOSE);
        for (McpSessionProvider.Session session : sessions) {
            String id = session.id().substring(session.id().lastIndexOf(':') + 1);
            combo.add(session.label() + " [" + id.substring(0, Math.min(8, id.length())) + "]");
        }
        select();
        combo.getParent().requestLayout();
    }

    private void select() {
        int i = indexOf(selectedId);
        combo.select(i + 1);
        combo.setToolTipText(selectedId == null ? "Choose the session that receives the text"
                : i < 0 ? UNAVAILABLE + ": " + selectedId
                : sessions.get(i).label() + "\n" + selectedId);
    }

    private void chosen() {
        int i = combo.getSelectionIndex() - 1;
        selectedId = i >= 0 && i < sessions.size() ? sessions.get(i).id() : null;
        combo.setItem(0, CHOOSE);
        select();
        log.debug("MCP session chosen: {}", selectedId);
        if (onChosen != null) onChosen.accept(selectedId);
    }

    private int indexOf(String id) {
        if (id == null) return -1;
        for (int i = 0; i < sessions.size(); i++) if (sessions.get(i).id().equals(id)) return i;
        return -1;
    }
}
