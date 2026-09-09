package com.sodol.japp.shared;

import com.sodol.infra.FileEncodingUtils;
import com.sodol.japp.core.ContentFrame;
import com.sodol.japp.renderers.TextRenderer;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Layout;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Saved source inside a rendered document's own frame, where displayed paragraphs have no source lines. */
public class FileSourceView extends Composite {
    private static final String DATA_KEY = FileSourceView.class.getName();
    private final ContentFrame frame;
    private final Layout editorLayout;
    private final Map<Control, Boolean> editorVisibility = new LinkedHashMap<>();
    private final Label title;
    private final TextRenderer text;

    private FileSourceView(ContentFrame frame) {
        super(frame, SWT.NONE);
        this.frame = frame;
        editorLayout = frame.getLayout();
        for (Control child : frame.getChildren()) {
            if (child != this) editorVisibility.put(child, child.getVisible());
        }
        setLayout(new GridLayout(1, false));
        Composite bar = new Composite(this, SWT.NONE);
        bar.setLayout(new GridLayout(2, false));
        bar.setLayoutData(new GridData(SWT.FILL, SWT.TOP, true, false));
        title = new Label(bar, SWT.NONE);
        title.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false));
        Button back = new Button(bar, SWT.PUSH);
        back.setText("Back to editor");
        back.addListener(SWT.Selection, e -> close());
        text = new TextRenderer(this, frame.getApp());
        text.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        StackLayout stack = new StackLayout();
        stack.topControl = this;
        frame.setLayout(stack);
        frame.setData(DATA_KEY, this);
    }

    /** Read before changing the UI; the document editor and its unsaved buffer remain intact. */
    public static void show(ContentFrame frame, Path path, int line) throws IOException {
        if (frame.isDisposed() || line < 1) return;
        String content = FileEncodingUtils.readWithDetection(path);
        FileSourceView view = (FileSourceView) frame.getData(DATA_KEY);
        if (view == null || view.isDisposed()) view = new FileSourceView(frame);
        view.title.setText("Saved source: " + path.getFileName() + ":" + line);
        view.title.setToolTipText(path.toString());
        view.text.setText(content);
        frame.layout(true, true);
        FileSourceView target = view;
        frame.getDisplay().asyncExec(() -> {
            if (!target.isDisposed()) target.text.showLine(line);
        });
    }

    private void close() {
        frame.setData(DATA_KEY, null);
        frame.setLayout(editorLayout);
        for (Map.Entry<Control, Boolean> entry : editorVisibility.entrySet()) {
            if (!entry.getKey().isDisposed()) entry.getKey().setVisible(entry.getValue());
        }
        dispose();
        frame.layout(true, true);
        frame.setFocus();
    }
}
