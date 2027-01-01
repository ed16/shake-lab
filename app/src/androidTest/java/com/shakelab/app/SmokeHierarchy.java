package com.shakelab.app;

import android.app.Activity;
import android.app.Instrumentation;
import android.app.UiAutomation;
import android.graphics.Rect;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Xml;
import android.view.accessibility.AccessibilityNodeInfo;

import org.xmlpull.v1.XmlSerializer;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;

/** Provides fresh accessibility snapshots to the emulator smoke script. */
public final class SmokeHierarchy extends Instrumentation {
    private File directory;

    @Override
    public void onCreate(Bundle arguments) {
        super.onCreate(arguments);
        String session = arguments.getString("session", "");
        if (!session.matches("smoke-hierarchy-[0-9a-f]{32}")) {
            finish(Activity.RESULT_CANCELED, new Bundle());
            return;
        }
        directory = new File(getTargetContext().getCacheDir(), session);
        start();
    }

    @Override
    public void onStart() {
        Bundle result = new Bundle();
        int status = Activity.RESULT_CANCELED;
        try {
            UiAutomation automation = getUiAutomation();
            File request = new File(directory, "request");
            File stop = new File(directory, "stop");
            if (!new File(directory, "ready").createNewFile()) {
                throw new IOException("Accessibility session already started");
            }
            long deadline = SystemClock.elapsedRealtime() + 660_000;
            while (directory.isDirectory() && !stop.exists() && SystemClock.elapsedRealtime() < deadline) {
                if (request.delete()) {
                    snapshot(automation);
                } else {
                    SystemClock.sleep(20);
                }
            }
            status = Activity.RESULT_OK;
        } catch (IOException | RuntimeException error) {
            result.putString("stream", error.toString());
        } finally {
            finish(status, result);
        }
    }

    private void snapshot(UiAutomation automation) throws IOException {
        File temporary = new File(directory, "writing");
        try (FileOutputStream stream = new FileOutputStream(temporary)) {
            XmlSerializer xml = Xml.newSerializer();
            xml.setOutput(stream, "UTF-8");
            xml.startDocument("UTF-8", true);
            xml.startTag(null, "hierarchy");
            automation.clearCache();
            AccessibilityNodeInfo root = automation.getRootInActiveWindow();
            if (root != null) {
                writeNode(xml, root);
            }
            xml.endTag(null, "hierarchy");
            xml.endDocument();
        }
        if (!temporary.renameTo(new File(directory, "response"))) {
            throw new IOException("Could not publish the accessibility snapshot");
        }
    }

    private static void writeNode(XmlSerializer xml, AccessibilityNodeInfo node) throws IOException {
        Rect bounds = new Rect();
        node.getBoundsInScreen(bounds);
        xml.startTag(null, "node");
        attribute(xml, "text", node.getText());
        attribute(xml, "content-desc", node.getContentDescription());
        attribute(xml, "class", node.getClassName());
        xml.attribute(null, "selected", Boolean.toString(node.isSelected()));
        xml.attribute(null, "enabled", Boolean.toString(node.isEnabled()));
        xml.attribute(null, "bounds", "[" + bounds.left + "," + bounds.top + "]["
                + bounds.right + "," + bounds.bottom + "]");
        for (int index = 0; index < node.getChildCount(); index++) {
            AccessibilityNodeInfo child = node.getChild(index);
            if (child != null && child.isVisibleToUser()) {
                writeNode(xml, child);
            }
        }
        xml.endTag(null, "node");
    }

    private static void attribute(XmlSerializer xml, String name, CharSequence value) throws IOException {
        xml.attribute(null, name, value == null ? "" : value.toString());
    }
}
