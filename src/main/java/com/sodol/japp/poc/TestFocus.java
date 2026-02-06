package com.sodol.japp.poc;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.LoggerContext;
import com.sodol.infra.UIAppender;
import com.sodol.japp.core.*;
import com.sodol.japp.core.cfg.FilePathFavoritesCfg;
import com.sodol.japp.core.layouts.FivePanelLayout;
import com.sodol.japp.core.layouts.LayoutName;
import com.sodol.japp.debug_api.DebugApiServer;
import com.sodol.japp.debug_api.DebugCursor;
import com.sodol.japp.debug_api.DebugCursorImage;
import com.sodol.japp.subapps.default_subapp.DefaultSubapp;
import com.sodol.japp.subapps.default_subapp.LogFrame;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.FocusEvent;
import org.eclipse.swt.events.FocusListener;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.events.SelectionListener;
import org.eclipse.swt.graphics.Color;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Event;
import org.eclipse.swt.widgets.Label;
import org.slf4j.LoggerFactory;

import java.lang.invoke.MethodHandles;

/*
    Route 1:

        The Full Event Chain: Click → Blue Border

      1. CLICK inside TestFrame
         └─► Windows: WM_LBUTTONDOWN to clicked control

      2. Widget.wmLButtonDown() [Widget.java:2134]
         └─► callWindowProc() → Windows DefWindowProc
         └─► DefWindowProc sends WM_SETFOCUS

      3. Widget.wmSetFocus() [Widget.java:2475]
         └─► sendFocusEvent(SWT.FocusIn)

      4. Control.sendFocusEvent() [Control.java:2969-2970]
         └─► case SWT.FocusIn: shell.setActiveControl(this)

      5. Shell.setActiveControl() [Shell.java:1508-1542]
         └─► activate = control.getPath()  // builds parent chain
         └─► for each control in path: sendEvent(SWT.Activate)

      6. CTabFolder receives SWT.Activate [CTabFolder.java:342]
         └─► onActivate(event)

      7. CTabFolder.onActivate() [CTabFolder.java:388-393]
         └─► this.highlight = true
         └─► redraw()

      8. CTabFolderRenderer.draw() [lines 836, 1511]
         └─► shouldHighlight() returns true
         └─► Draws blue selection background

 */

/*
    Point of interest:
    org.eclipse.swt.widgets.Shell.setActiveControl(org.eclipse.swt.widgets.Control, int)

    Shell keeps "lastActive".
    When a new control becomes "active", setActiveControl builds parent chains for new and old, and sends
    deactivate and activate to the _difference tails_.

 */

/*
    Note: CTabItem is not an SWT Control (extends Item extends Widget) and apparently does not get focus
    nor gets activated.

 */

public class TestFocus extends BaseApp {
    private static final org.slf4j.Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    @Override
    protected void init(String[] args) {
        Globals.app = this;

        initArgsAndLogging(args);

        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        Logger rootLogger = context.getLogger(Logger.ROOT_LOGGER_NAME);
        rootLogger.setLevel(Level.TRACE);

        Logger sodolLogger = context.getLogger("com.sodol");
        sodolLogger.setLevel(Level.TRACE);

        initUI();

        initBaseAppPhase01();

        initAppMenu();

        switchLayout(LayoutName.FIVE_PANEL);


        defaultSubapp = new DefaultSubapp(this);
        defaultSubapp.initSubapp();

        route(defaultSubapp.getLogFrame(), PanelName.BOTTOM);
        defaultSubapp.getLogFrame().setTextFilter("FCSS");

        TestSubapp testSubapp = new TestSubapp(this);

        TestFrame testFrame01 = new TestFrame(testSubapp);
        route(testFrame01, PanelName.CENTER_LEFT);

        TestFrame testFrame02 = new TestFrame(testSubapp);
        route(testFrame02, PanelName.CENTER_RIGHT);

        TestFrame testFrame03 = new TestFrame(testSubapp);
        route(testFrame03, PanelName.CENTER_RIGHT);

        getDisplay().addFilter(SWT.FocusIn, this::onTestFocusIn);
        getDisplay().addFilter(SWT.FocusOut, this::onFocusOut);

        PanelName[] panelNames = layout.getAvailablePanels();
        for (PanelName panelName : panelNames) {

            DSPanel dsPanel = layout.getPanel(panelName);

            dsPanel.addSelectionListener(new SelectionListener() {
                @Override
                public void widgetSelected(SelectionEvent e) {
                    //log.info("FCSS {}", e);
                }

                @Override
                public void widgetDefaultSelected(SelectionEvent e) {
                    //log.info("FCSS {}", e);
                }
            });

            dsPanel.addFocusListener(new FocusListener() {
                @Override
                public void focusGained(FocusEvent e) {
                    //log.info("FCSS {}", e);
                }

                @Override
                public void focusLost(FocusEvent e) {
                    //log.info("FCSS {}", e);
                }
            });

            dsPanel.addListener(SWT.Activate, event -> {
                //log.info("FCSS SWT.Activate {} {}", dsPanel, event);
            });
        }

        getMenu().getFileMenu().addListener(SWT.Show, e -> {
            // Called before menu is displayed

            //log.info("FCSS File menu: focused control: {}", getDisplay().getFocusControl());
            log.info("FCSS active frame: {} ", layout.getActivePanel().getActiveFrame());
        });

        layout.addListener(SWT.Activate, event -> {
            //log.info("FCSS Layout activate");
        });

        layout.addListener(SWT.Deactivate, event -> {
            //log.info("FCSS layout deactivate");
        });
    }

    private void onTestFocusIn(Event event) {
        //log.info("FCSS {}", event);
    }

    private void onFocusOut(Event event) {
        //log.info("{}", event);
    }

    @Override
    protected void onAppClose() {
        shell.dispose();
    }

    public static void main(String[] args) {
        new TestFocus().run(args);
    }

    class TestSubapp extends Subapp {

        public TestSubapp(App app) {
            super(app);
        }

        @Override
        public void initSubapp() {

        }

        @Override
        public void stopSubapp() {

        }
    }

    class TestFrame extends ContentFrame {

        private static final int[][] COLORS = {
                {255, 200, 200},  // Light red
                {200, 255, 200},  // Light green
                {200, 200, 255},  // Light blue
                {255, 255, 200},  // Light yellow
                {255, 200, 255},  // Light magenta
                {200, 255, 255},  // Light cyan
        };

        public static int counter;

        protected int id = ++counter;

        public TestFrame(Subapp owner) {
            super(owner);
            createContent();
            this.addFocusListener(new FocusListener() {
                @Override
                public void focusGained(FocusEvent e) {
                    log.info("FCSS focus gained in frame: {}", TestFrame.this);
                }

                @Override
                public void focusLost(FocusEvent e) {

                }
            });
        }

        @Override
        public void createContent() {
            int[] rgb = COLORS[(id - 1) % COLORS.length];
            setBackground(new Color(getDisplay(), rgb[0], rgb[1], rgb[2]));

            setLayout(new GridLayout(1, false));

/*
            Label label = new Label(this, SWT.CENTER);
            label.setText(String.valueOf(id));
            label.setBackground(getBackground());
            label.setLayoutData(new GridData(SWT.CENTER, SWT.CENTER, true, true));
*/
        }

        @Override
        public String getTitle() {
            return "TestFrame " + id;
        }

        @Override
        public String toString() {
            return "TestFrame{" +
                    "id=" + id +
                    '}';
        }
    }
}
