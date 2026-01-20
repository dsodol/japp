package com.sodol.dscw;

import com.sodol.infra.ErrorCollector;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Rectangle;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Dialog;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * Dialog showing collected ERROR level log events.
 */
public class ErrorListDialog extends Dialog {

    protected final App app;

    public App getApp() {
        return app;
    }

    public ErrorListDialog(Shell parent, App app) {
        super(parent, SWT.DIALOG_TRIM | SWT.APPLICATION_MODAL | SWT.RESIZE);
        this.app = app;
        setText("Error Log");
    }

    public void open() {
        Shell parent = getParent();
        Shell shell = new Shell(parent, getStyle());
        shell.setText(getText());
        shell.setSize(700, 400);
        createContents(shell);
        centerOnParent(shell, parent);
        shell.open();

        Display display = parent.getDisplay();
        while (!shell.isDisposed()) {
            if (!display.readAndDispatch()) {
                display.sleep();
            }
        }
    }

    private void createContents(Shell shell) {
        shell.setLayout(new GridLayout(1, false));

        // Error table
        Table table = new Table(shell, SWT.BORDER | SWT.FULL_SELECTION | SWT.V_SCROLL | SWT.H_SCROLL);
        table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
        table.setHeaderVisible(true);
        table.setLinesVisible(true);
        table.setFont(this.getApp().getAppFont());

        TableColumn colTime = new TableColumn(table, SWT.NONE);
        colTime.setText("Time");
        colTime.setWidth(150);

        TableColumn colSource = new TableColumn(table, SWT.NONE);
        colSource.setText("Source");
        colSource.setWidth(200);

        TableColumn colMessage = new TableColumn(table, SWT.NONE);
        colMessage.setText("Message");
        colMessage.setWidth(320);

        // Populate with errors (newest first)
        ErrorCollector collector = this.getApp().getErrorCollector();
        if (collector != null) {
            List<ErrorCollector.ErrorEntry> errors = collector.getErrors();
            // Show newest first
            for (int i = errors.size() - 1; i >= 0; i--) {
                ErrorCollector.ErrorEntry e = errors.get(i);
                TableItem item = new TableItem(table, SWT.NONE);
                LocalDateTime ldt = LocalDateTime.ofInstant(e.timestamp(), ZoneId.systemDefault());
                item.setText(0, ldt.format(this.getApp().TIMESTAMP_FORMAT));
                item.setText(1, shortenLogger(e.logger()));
                item.setText(2, e.message());
            }
        }

        // Button row
        org.eclipse.swt.widgets.Composite buttonRow = new org.eclipse.swt.widgets.Composite(shell, SWT.NONE);
        buttonRow.setLayoutData(new GridData(SWT.RIGHT, SWT.CENTER, true, false));
        buttonRow.setLayout(new GridLayout(2, false));

        Button clearBtn = new Button(buttonRow, SWT.PUSH);
        clearBtn.setText("Clear All");
        clearBtn.addListener(SWT.Selection, e -> {
            if (collector != null) {
                collector.clearErrors();
            }
            shell.close();
        });

        Button closeBtn = new Button(buttonRow, SWT.PUSH);
        closeBtn.setText("Close");
        closeBtn.addListener(SWT.Selection, e -> shell.close());
    }

    /**
     * Shorten logger name to just the class name.
     */
    private String shortenLogger(String logger) {
        if (logger == null) return "";
        int lastDot = logger.lastIndexOf('.');
        return lastDot >= 0 ? logger.substring(lastDot + 1) : logger;
    }

    private void centerOnParent(Shell shell, Shell parent) {
        Rectangle parentBounds = parent.getBounds();
        Rectangle shellBounds = shell.getBounds();
        int x = parentBounds.x + (parentBounds.width - shellBounds.width) / 2;
        int y = parentBounds.y + (parentBounds.height - shellBounds.height) / 2;
        shell.setLocation(x, y);
    }
}
