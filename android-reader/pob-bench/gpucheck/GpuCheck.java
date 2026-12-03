package tw.poepocket.gpucheck;

import android.app.Activity;
import android.app.ActivityManager;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.pm.FeatureInfo;
import android.opengl.EGL14;
import android.opengl.EGLConfig;
import android.opengl.EGLContext;
import android.opengl.EGLDisplay;
import android.opengl.EGLSurface;
import android.opengl.GLES20;
import android.os.Build;
import android.os.Bundle;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

/** Tiny phone check for PobBench: reports GPU name, Vulkan level and texture-compression support. No native code, <1 MB. */
public class GpuCheck extends Activity {
    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        final String text = report();
        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(24, 48, 24, 24);
        Button copy = new Button(this);
        copy.setText("複製報告（貼給小克／朋友）");
        copy.setOnClickListener(v -> {
            ((ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE)).setPrimaryClip(ClipData.newPlainText("gpucheck", text));
            Toast.makeText(this, "已複製", Toast.LENGTH_SHORT).show();
        });
        root.addView(copy);
        TextView out = new TextView(this);
        out.setTextSize(12);
        out.setTypeface(android.graphics.Typeface.MONOSPACE);
        out.setTextIsSelectable(true);
        out.setText(text);
        ScrollView sv = new ScrollView(this);
        sv.addView(out);
        root.addView(sv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        setContentView(root);
    }

    private String report() {
        StringBuilder sb = new StringBuilder("GPU 檢查（PobBench 用）\n");
        sb.append(Build.MANUFACTURER).append(' ').append(Build.MODEL).append("  Android ").append(Build.VERSION.RELEASE)
          .append(" (API ").append(Build.VERSION.SDK_INT).append(")\n");
        sb.append("SoC: ").append(Build.VERSION.SDK_INT >= 31 ? Build.SOC_MANUFACTURER + " " + Build.SOC_MODEL : "n/a").append('\n');
        sb.append("ABI: ").append(String.join(",", Build.SUPPORTED_ABIS)).append('\n');
        try {
            ActivityManager.MemoryInfo mi = new ActivityManager.MemoryInfo();
            ((ActivityManager) getSystemService(Context.ACTIVITY_SERVICE)).getMemoryInfo(mi);
            sb.append("RAM: ").append(mi.totalMem / 1048576).append(" MB\n");
        } catch (Throwable t) { }
        sb.append("\n== 系統功能（Vulkan／OpenGL ES）==\n");
        try {
            FeatureInfo[] fs = getPackageManager().getSystemAvailableFeatures();
            boolean any = false;
            if (fs != null) for (FeatureInfo f : fs) {
                if (f.name != null && (f.name.contains("vulkan") || f.name.contains("opengles"))) {
                    sb.append(f.name).append(" = 0x").append(Integer.toHexString(f.version)).append('\n');
                    any = true;
                } else if (f.name == null && f.reqGlEsVersion != 0) {
                    sb.append("OpenGL ES ").append(f.getGlEsVersion()).append('\n');
                    any = true;
                }
            }
            if (!any) sb.append("（沒有列出 Vulkan 功能：手機可能不支援 Vulkan）\n");
            sb.append("說明：vulkan.version 0x401000 = Vulkan 1.1；0x403000 = 1.3；沒有這一行 = 不支援。\n");
        } catch (Throwable t) { sb.append("讀取失敗 ").append(t).append('\n'); }
        sb.append("\n== OpenGL ES（顯示晶片）==\n");
        sb.append(gl());
        return sb.toString();
    }

    private String gl() {
        StringBuilder sb = new StringBuilder();
        EGLDisplay dpy = null; EGLContext ctx = null; EGLSurface surf = null;
        try {
            dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY);
            int[] ver = new int[2];
            EGL14.eglInitialize(dpy, ver, 0, ver, 1);
            int[] cfgAttrs = {EGL14.EGL_RENDERABLE_TYPE, 4 /* ES3 bit */, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE};
            EGLConfig[] cfgs = new EGLConfig[1]; int[] n = new int[1];
            EGL14.eglChooseConfig(dpy, cfgAttrs, 0, cfgs, 0, 1, n, 0);
            if (n[0] == 0) {
                int[] a2 = {EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_NONE};
                EGL14.eglChooseConfig(dpy, a2, 0, cfgs, 0, 1, n, 0);
            }
            int[] ctxAttrs = {EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE};
            ctx = EGL14.eglCreateContext(dpy, cfgs[0], EGL14.EGL_NO_CONTEXT, ctxAttrs, 0);
            surf = EGL14.eglCreatePbufferSurface(dpy, cfgs[0], new int[]{EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE}, 0);
            EGL14.eglMakeCurrent(dpy, surf, surf, ctx);
            String ext = String.valueOf(GLES20.glGetString(GLES20.GL_EXTENSIONS));
            sb.append("GL_VENDOR   : ").append(GLES20.glGetString(GLES20.GL_VENDOR)).append('\n');
            sb.append("GL_RENDERER : ").append(GLES20.glGetString(GLES20.GL_RENDERER)).append('\n');
            sb.append("GL_VERSION  : ").append(GLES20.glGetString(GLES20.GL_VERSION)).append('\n');
            String[] want = {"GL_EXT_texture_compression_s3tc", "GL_EXT_texture_compression_bptc", "GL_EXT_texture_compression_rgtc",
                             "GL_KHR_texture_compression_astc_ldr", "GL_EXT_texture_compression_s3tc_srgb"};
            sb.append("\n貼圖壓縮（PoB 需要 BC＝s3tc／bptc／rgtc）：\n");
            for (String w : want) sb.append(ext.contains(w) ? "  有  " : "  無  ").append(w).append('\n');
        } catch (Throwable t) {
            sb.append("OpenGL 讀取失敗 ").append(t).append('\n');
        } finally {
            try {
                if (dpy != null) {
                    EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT);
                    if (surf != null) EGL14.eglDestroySurface(dpy, surf);
                    if (ctx != null) EGL14.eglDestroyContext(dpy, ctx);
                    EGL14.eglTerminate(dpy);
                }
            } catch (Throwable ignored) { }
        }
        return sb.toString();
    }
}
