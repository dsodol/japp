package com.sodol.infra.windows;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.lang.foreign.*;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;

/**
 * Windows 10+ Toast Notifications via WinRT.
 * Shows notifications that appear in Action Center.
 *
 * Requires AppUserModelID to be set on the process (already done in BaseApp).
 *
 * Usage:
 *   ToastNotification.show("Title", "Message", ToastNotification.Type.INFO);
 */
public final class WindowsNotification {

    private static final Logger log = LoggerFactory.getLogger(MethodHandles.lookup().lookupClass());

    private static final Linker LINKER = WinRT.getLinker();

    public enum Type {
        INFO,
        WARNING,
        ERROR
    }

    // IToastNotificationManagerStatics: {50AC103F-D235-4598-BBEF-98FE4D1A3AD4}
    private static final int IID_TOAST_MANAGER_DATA1 = 0x50AC103F;
    private static final short IID_TOAST_MANAGER_DATA2 = (short) 0xD235;
    private static final short IID_TOAST_MANAGER_DATA3 = (short) 0x4598;
    private static final byte[] IID_TOAST_MANAGER_DATA4 = {
        (byte) 0xBB, (byte) 0xEF, (byte) 0x98, (byte) 0xFE,
        (byte) 0x4D, (byte) 0x1A, (byte) 0x3A, (byte) 0xD4
    };

    // IToastNotificationFactory: {04124B20-82C6-4229-B109-FD9ED4662B53}
    private static final int IID_TOAST_FACTORY_DATA1 = 0x04124B20;
    private static final short IID_TOAST_FACTORY_DATA2 = (short) 0x82C6;
    private static final short IID_TOAST_FACTORY_DATA3 = (short) 0x4229;
    private static final byte[] IID_TOAST_FACTORY_DATA4 = {
        (byte) 0xB1, (byte) 0x09, (byte) 0xFD, (byte) 0x9E,
        (byte) 0xD4, (byte) 0x66, (byte) 0x2B, (byte) 0x53
    };

    // IXmlDocumentIO: {6CD0E74E-EE65-4489-9EBF-CA43E87BA637}
    private static final int IID_XML_DOCUMENT_IO_DATA1 = 0x6CD0E74E;
    private static final short IID_XML_DOCUMENT_IO_DATA2 = (short) 0xEE65;
    private static final short IID_XML_DOCUMENT_IO_DATA3 = (short) 0x4489;
    private static final byte[] IID_XML_DOCUMENT_IO_DATA4 = {
        (byte) 0x9E, (byte) 0xBF, (byte) 0xCA, (byte) 0x43,
        (byte) 0xE8, (byte) 0x7B, (byte) 0xA6, (byte) 0x37
    };

    // IXmlDocument: {F7F3A506-1E87-42D6-BCFB-B8C809FA5494}
    private static final int IID_XML_DOCUMENT_DATA1 = 0xF7F3A506;
    private static final short IID_XML_DOCUMENT_DATA2 = (short) 0x1E87;
    private static final short IID_XML_DOCUMENT_DATA3 = (short) 0x42D6;
    private static final byte[] IID_XML_DOCUMENT_DATA4 = {
        (byte) 0xBC, (byte) 0xFB, (byte) 0xB8, (byte) 0xC8,
        (byte) 0x09, (byte) 0xFA, (byte) 0x54, (byte) 0x94
    };

    // IActivationFactory: {00000035-0000-0000-C000-000000000046}
    private static final int IID_ACTIVATION_FACTORY_DATA1 = 0x00000035;
    private static final short IID_ACTIVATION_FACTORY_DATA2 = (short) 0x0000;
    private static final short IID_ACTIVATION_FACTORY_DATA3 = (short) 0x0000;
    private static final byte[] IID_ACTIVATION_FACTORY_DATA4 = {
        (byte) 0xC0, (byte) 0x00, (byte) 0x00, (byte) 0x00,
        (byte) 0x00, (byte) 0x00, (byte) 0x00, (byte) 0x46
    };

    // WinRT class names
    private static final String CLASS_TOAST_NOTIFICATION_MANAGER =
        "Windows.UI.Notifications.ToastNotificationManager";
    private static final String CLASS_TOAST_NOTIFICATION =
        "Windows.UI.Notifications.ToastNotification";
    private static final String CLASS_XML_DOCUMENT =
        "Windows.Data.Xml.Dom.XmlDocument";

    // Vtable indices (after IInspectable: 0-2 IUnknown, 3-5 IInspectable)
    private static final int VTABLE_CREATE_TOAST_NOTIFIER = 6;
    private static final int VTABLE_CREATE_TOAST_NOTIFIER_WITH_ID = 7;
    private static final int VTABLE_CREATE_TOAST_NOTIFICATION = 6;
    private static final int VTABLE_SHOW = 6;
    private static final int VTABLE_LOAD_XML = 6;

    // AppUserModelID - cached from system property or default
    private static String appUserModelId;
    private static String appDisplayName;
    private static String appIconPath;
    private static boolean aumidRegistered = false;

    private WindowsNotification() {}

    /**
     * Set the AppUserModelID to use for toast notifications.
     * Also registers the AUMID in the Windows registry for Action Center support.
     *
     * @param id AppUserModelID (e.g., "CompanyName.AppName")
     */
    public static void setAppUserModelId(String id) {
        setAppUserModelId(id, null, null);
    }

    /**
     * Set the AppUserModelID with display name and icon for toast notifications.
     * Registers the AUMID in the Windows registry for proper Action Center support.
     *
     * @param id          AppUserModelID (e.g., "CompanyName.AppName")
     * @param displayName Display name shown in Action Center (uses id if null)
     * @param iconPath    Absolute path to .ico file (optional but recommended)
     */
    public static void setAppUserModelId(String id, String displayName, String iconPath) {
        appUserModelId = id;
        appDisplayName = displayName != null ? displayName : id;
        appIconPath = iconPath;

        // Register AUMID in registry for toast notifications
        if (!aumidRegistered && id != null && !id.isEmpty()) {
            boolean success = Advapi32.registerToastAumid(id, appDisplayName, appIconPath);
            if (success) {
                log.info("Registered AUMID for toasts: {} (display: {})", id, appDisplayName);
                aumidRegistered = true;
            } else {
                log.warn("Failed to register AUMID in registry: {}", id);
            }
        }
    }

    /**
     * Show a toast notification.
     *
     * @param title   Notification title
     * @param message Notification message body
     * @param type    Type (INFO, WARNING, ERROR) - affects the icon shown
     * @return true if notification was shown, false on error
     */
    public static boolean show(String title, String message, Type type) {
        log.debug("show(title={}, message={}, type={})", title, message, type);

        if (!WinRT.initialize()) {
            log.error("Failed to initialize WinRT");
            return false;
        }

        try (Arena arena = Arena.ofConfined()) {
            // Step 1: Get ToastNotificationManager factory
            MemorySegment toastManager = WinRT.getActivationFactory(arena,
                CLASS_TOAST_NOTIFICATION_MANAGER,
                IID_TOAST_MANAGER_DATA1, IID_TOAST_MANAGER_DATA2,
                IID_TOAST_MANAGER_DATA3, IID_TOAST_MANAGER_DATA4);

            if (toastManager == null) {
                log.error("Failed to get ToastNotificationManager factory");
                return false;
            }

            MemorySegment toastNotifier = null;
            MemorySegment xmlDoc = null;
            MemorySegment toastNotification = null;

            try {
                // Step 2: Create ToastNotifier (with or without AppUserModelID)
                toastNotifier = createToastNotifier(arena, toastManager);
                if (toastNotifier == null) {
                    log.error("Failed to create ToastNotifier");
                    return false;
                }

                // Step 3: Create XmlDocument and load toast XML
                xmlDoc = createXmlDocument(arena, title, message, type);
                if (xmlDoc == null) {
                    log.error("Failed to create XmlDocument");
                    return false;
                }

                // Step 4: Create ToastNotification from XmlDocument
                toastNotification = createToastNotification(arena, xmlDoc);
                if (toastNotification == null) {
                    log.error("Failed to create ToastNotification");
                    return false;
                }

                // Step 5: Show the notification
                boolean success = showNotification(toastNotifier, toastNotification);
                if (success) {
                    log.debug("Toast notification shown successfully");
                }
                return success;

            } finally {
                // Release all COM objects
                if (toastNotification != null) WinRT.release(toastNotification);
                if (xmlDoc != null) WinRT.release(xmlDoc);
                if (toastNotifier != null) WinRT.release(toastNotifier);
                WinRT.release(toastManager);
            }

        } catch (Throwable t) {
            log.error("show() failed with exception", t);
            return false;
        }
    }

    /**
     * Show an INFO toast notification.
     */
    public static boolean showInfo(String title, String message) {
        return show(title, message, Type.INFO);
    }

    /**
     * Show a WARNING toast notification.
     */
    public static boolean showWarning(String title, String message) {
        return show(title, message, Type.WARNING);
    }

    /**
     * Show an ERROR toast notification.
     */
    public static boolean showError(String title, String message) {
        return show(title, message, Type.ERROR);
    }

    private static MemorySegment createToastNotifier(Arena arena, MemorySegment toastManager) throws Throwable {
        MemorySegment vtable = toastManager.get(ValueLayout.ADDRESS, 0).reinterpret(8 * 16);
        MemorySegment ppNotifier = arena.allocate(ValueLayout.ADDRESS);

        int hr;
        String effectiveAppId = getEffectiveAppUserModelId();

        if (effectiveAppId != null && !effectiveAppId.isEmpty()) {
            // Use CreateToastNotifierWithId
            MemorySegment hAppId = WinRT.createString(arena, effectiveAppId);
            if (hAppId == null) {
                log.warn("Failed to create HSTRING for AppUserModelID, falling back to default");
                // Fall through to no-arg version
            } else {
                try {
                    MemorySegment methodPtr = vtable.get(ValueLayout.ADDRESS, VTABLE_CREATE_TOAST_NOTIFIER_WITH_ID * 8L);
                    MethodHandle method = LINKER.downcallHandle(methodPtr, FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,    // HRESULT
                        ValueLayout.ADDRESS,     // this
                        ValueLayout.ADDRESS,     // HSTRING appId
                        ValueLayout.ADDRESS      // IToastNotifier** result
                    ));
                    hr = (int) method.invokeExact(toastManager, hAppId, ppNotifier);
                    if (hr >= 0) {
                        MemorySegment notifier = ppNotifier.get(ValueLayout.ADDRESS, 0);
                        if (notifier.address() != 0) {
                            log.debug("Created ToastNotifier with AppUserModelID: {}", effectiveAppId);
                            return notifier.reinterpret(8);
                        }
                    }
                    log.warn("CreateToastNotifierWithId failed: HRESULT={}, trying without ID",
                        String.format("0x%08X", hr));
                } finally {
                    WinRT.deleteString(hAppId);
                }
            }
        }

        // Use CreateToastNotifier (no appId)
        MemorySegment methodPtr = vtable.get(ValueLayout.ADDRESS, VTABLE_CREATE_TOAST_NOTIFIER * 8L);
        MethodHandle method = LINKER.downcallHandle(methodPtr, FunctionDescriptor.of(
            ValueLayout.JAVA_INT,    // HRESULT
            ValueLayout.ADDRESS,     // this
            ValueLayout.ADDRESS      // IToastNotifier** result
        ));
        hr = (int) method.invokeExact(toastManager, ppNotifier);
        if (hr < 0) {
            log.error("CreateToastNotifier failed: HRESULT={}", String.format("0x%08X", hr));
            return null;
        }

        MemorySegment notifier = ppNotifier.get(ValueLayout.ADDRESS, 0);
        if (notifier.address() == 0) {
            return null;
        }
        log.debug("Created ToastNotifier (default)");
        return notifier.reinterpret(8);
    }

    private static MemorySegment createXmlDocument(Arena arena, String title, String message, Type type)
            throws Throwable {
        // Get XmlDocument activation factory (must use IActivationFactory GUID, not IXmlDocument)
        MemorySegment xmlFactory = WinRT.getActivationFactory(arena,
            CLASS_XML_DOCUMENT,
            IID_ACTIVATION_FACTORY_DATA1, IID_ACTIVATION_FACTORY_DATA2,
            IID_ACTIVATION_FACTORY_DATA3, IID_ACTIVATION_FACTORY_DATA4);

        if (xmlFactory == null) {
            log.error("Failed to get XmlDocument factory");
            return null;
        }

        try {
            // Create XmlDocument instance by activating the factory
            // For XmlDocument, we need to use IActivationFactory::ActivateInstance (index 6)
            MemorySegment vtable = xmlFactory.get(ValueLayout.ADDRESS, 0).reinterpret(8 * 16);
            MemorySegment ppXmlDoc = arena.allocate(ValueLayout.ADDRESS);

            MemorySegment activatePtr = vtable.get(ValueLayout.ADDRESS, 6 * 8L);
            MethodHandle activate = LINKER.downcallHandle(activatePtr, FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // HRESULT
                ValueLayout.ADDRESS,     // this (IActivationFactory)
                ValueLayout.ADDRESS      // IInspectable** instance
            ));

            int hr = (int) activate.invokeExact(xmlFactory, ppXmlDoc);
            if (hr < 0) {
                log.error("ActivateInstance for XmlDocument failed: HRESULT={}", String.format("0x%08X", hr));
                return null;
            }

            MemorySegment xmlDoc = ppXmlDoc.get(ValueLayout.ADDRESS, 0);
            if (xmlDoc.address() == 0) {
                return null;
            }
            xmlDoc = xmlDoc.reinterpret(8);

            // Now query for IXmlDocumentIO to call LoadXml
            MemorySegment xmlDocIO = queryInterface(arena, xmlDoc,
                IID_XML_DOCUMENT_IO_DATA1, IID_XML_DOCUMENT_IO_DATA2,
                IID_XML_DOCUMENT_IO_DATA3, IID_XML_DOCUMENT_IO_DATA4);

            if (xmlDocIO == null) {
                log.error("Failed to query IXmlDocumentIO");
                WinRT.release(xmlDoc);
                return null;
            }

            try {
                // Build toast XML
                String xml = buildToastXml(title, message, type);
                MemorySegment hXml = WinRT.createString(arena, xml);
                if (hXml == null) {
                    WinRT.release(xmlDoc);
                    return null;
                }

                try {
                    // Call IXmlDocumentIO::LoadXml
                    MemorySegment ioVtable = xmlDocIO.get(ValueLayout.ADDRESS, 0).reinterpret(8 * 16);
                    MemorySegment loadXmlPtr = ioVtable.get(ValueLayout.ADDRESS, VTABLE_LOAD_XML * 8L);
                    MethodHandle loadXml = LINKER.downcallHandle(loadXmlPtr, FunctionDescriptor.of(
                        ValueLayout.JAVA_INT,    // HRESULT
                        ValueLayout.ADDRESS,     // this
                        ValueLayout.ADDRESS      // HSTRING xml
                    ));

                    hr = (int) loadXml.invokeExact(xmlDocIO, hXml);
                    if (hr < 0) {
                        log.error("LoadXml failed: HRESULT={}", String.format("0x%08X", hr));
                        WinRT.release(xmlDoc);
                        return null;
                    }

                    log.debug("Loaded toast XML into XmlDocument");
                    return xmlDoc;

                } finally {
                    WinRT.deleteString(hXml);
                }
            } finally {
                WinRT.release(xmlDocIO);
            }

        } finally {
            WinRT.release(xmlFactory);
        }
    }

    private static MemorySegment createToastNotification(Arena arena, MemorySegment xmlDoc) throws Throwable {
        // Get ToastNotification factory
        MemorySegment toastFactory = WinRT.getActivationFactory(arena,
            CLASS_TOAST_NOTIFICATION,
            IID_TOAST_FACTORY_DATA1, IID_TOAST_FACTORY_DATA2,
            IID_TOAST_FACTORY_DATA3, IID_TOAST_FACTORY_DATA4);

        if (toastFactory == null) {
            log.error("Failed to get ToastNotification factory");
            return null;
        }

        try {
            // Call IToastNotificationFactory::CreateToastNotification(IXmlDocument*)
            MemorySegment vtable = toastFactory.get(ValueLayout.ADDRESS, 0).reinterpret(8 * 16);
            MemorySegment ppToast = arena.allocate(ValueLayout.ADDRESS);

            MemorySegment createPtr = vtable.get(ValueLayout.ADDRESS, VTABLE_CREATE_TOAST_NOTIFICATION * 8L);
            MethodHandle create = LINKER.downcallHandle(createPtr, FunctionDescriptor.of(
                ValueLayout.JAVA_INT,    // HRESULT
                ValueLayout.ADDRESS,     // this
                ValueLayout.ADDRESS,     // IXmlDocument* content
                ValueLayout.ADDRESS      // IToastNotification** result
            ));

            int hr = (int) create.invokeExact(toastFactory, xmlDoc, ppToast);
            if (hr < 0) {
                log.error("CreateToastNotification failed: HRESULT={}", String.format("0x%08X", hr));
                return null;
            }

            MemorySegment toast = ppToast.get(ValueLayout.ADDRESS, 0);
            if (toast.address() == 0) {
                return null;
            }

            log.debug("Created ToastNotification");
            return toast.reinterpret(8);

        } finally {
            WinRT.release(toastFactory);
        }
    }

    private static boolean showNotification(MemorySegment toastNotifier, MemorySegment toastNotification)
            throws Throwable {
        // Call IToastNotifier::Show(IToastNotification*)
        MemorySegment vtable = toastNotifier.get(ValueLayout.ADDRESS, 0).reinterpret(8 * 16);
        MemorySegment showPtr = vtable.get(ValueLayout.ADDRESS, VTABLE_SHOW * 8L);
        MethodHandle showMethod = LINKER.downcallHandle(showPtr, FunctionDescriptor.of(
            ValueLayout.JAVA_INT,    // HRESULT
            ValueLayout.ADDRESS,     // this
            ValueLayout.ADDRESS      // IToastNotification* notification
        ));

        int hr = (int) showMethod.invokeExact(toastNotifier, toastNotification);
        if (hr < 0) {
            log.error("Show failed: HRESULT={}", String.format("0x%08X", hr));
            return false;
        }

        return true;
    }

    private static MemorySegment queryInterface(Arena arena, MemorySegment obj,
            int iidData1, short iidData2, short iidData3, byte[] iidData4) throws Throwable {
        MemorySegment vtable = obj.get(ValueLayout.ADDRESS, 0).reinterpret(8 * 16);
        MemorySegment queryPtr = vtable.get(ValueLayout.ADDRESS, 0);  // QueryInterface at index 0

        MemorySegment iid = WinRT.allocateGuid(arena, iidData1, iidData2, iidData3, iidData4);
        MemorySegment ppResult = arena.allocate(ValueLayout.ADDRESS);

        MethodHandle query = LINKER.downcallHandle(queryPtr, FunctionDescriptor.of(
            ValueLayout.JAVA_INT,    // HRESULT
            ValueLayout.ADDRESS,     // this
            ValueLayout.ADDRESS,     // REFIID
            ValueLayout.ADDRESS      // void** ppv
        ));

        int hr = (int) query.invokeExact(obj, iid, ppResult);
        if (hr < 0) {
            return null;
        }

        MemorySegment result = ppResult.get(ValueLayout.ADDRESS, 0);
        if (result.address() == 0) {
            return null;
        }
        return result.reinterpret(8);
    }

    private static String buildToastXml(String title, String message, Type type) {
        // Escape XML special characters
        title = escapeXml(title);
        message = escapeXml(message);

        // Build toast XML - using ToastGeneric template
        StringBuilder xml = new StringBuilder();
        xml.append("<toast>");
        xml.append("<visual>");
        xml.append("<binding template=\"ToastGeneric\">");
        xml.append("<text>").append(title).append("</text>");
        xml.append("<text>").append(message).append("</text>");
        xml.append("</binding>");
        xml.append("</visual>");
        xml.append("</toast>");

        return xml.toString();
    }

    private static String escapeXml(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;")
                .replace("'", "&apos;");
    }

    private static String getEffectiveAppUserModelId() {
        if (appUserModelId != null) {
            return appUserModelId;
        }
        // Try to get from system property (set by BaseApp)
        return System.getProperty("app.userModelId");
    }
}
