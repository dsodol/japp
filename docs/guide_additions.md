# Guide Additions

This document captures additions and clarifications to the main guides discovered during development.

## 1. Frame settings (configuration) persistence
If a frame has settings it needs to persist, it SHOULD NOT have a separate Cfg class.
It should implement DS_SingleRowCfg.

MyFrame implements DS_SingleRowCfg {
    @DS_ORM Integer mySettingCfg;
}

## 2. SWT fixes

Note we compile SWT from source (which is in the project).

1. Register exe's icon instead of generic app icon

2. DS_CustomControl - Extension point for custom controls (2026-01-20)

   **Problem:** SWT's Control class has package-private abstract methods `windowClass()` and `windowProc()`
   that cannot be overridden from outside the `org.eclipse.swt.widgets` package.

   **Solution:** Added ONE new class to SWT:

   **File:** `org/eclipse/swt/widgets/DS_CustomControl.java`

   ```java
   public class DS_CustomControl extends Control {
       public DS_CustomControl(Composite parent, int style) {
           super(parent, style);
       }

       @Override
       TCHAR windowClass() {
           return display.windowClass;
       }

       @Override
       long windowProc() {
           return display.windowProc;
       }

       @Override
       protected void checkSubclass() {
           // Allow subclassing from any package
       }
   }
   ```

   **Usage:** Extend `DS_CustomControl` instead of `Control`:

   ```java
   import org.eclipse.swt.widgets.DS_CustomControl;

   public class MyCustomControl extends DS_CustomControl {
       public MyCustomControl(Composite parent, int style) {
           super(parent, style);
       }
   }
   ```

   **Benefits:**
   - ONE new file, ZERO modifications to existing SWT files
   - Clean extension point for all future custom controls

## 3. Default subapp

Note: DefaultSubapp ALWAYS EXISTS AND ALWAYS ENABLED. 

It is initialized before all other subapps;
subapps can refer to the frames from default subapp (e.g. FileBrowser2).

## 4. No lambdas except for streams 
Use methods instead of lambdas whenever possible.
