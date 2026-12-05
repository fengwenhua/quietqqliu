package com.quietqqliu.app.hooks;

import android.os.SystemClock;
import android.webkit.ValueCallback;

import com.quietqqliu.app.Feature;
import com.quietqqliu.app.HookState;

import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

import io.github.libxposed.api.XposedModule;

/**
 * AD-15 搜索结果广告（QQ浏览器 20.8.5.5057 新增）。
 *
 * <p>20.8.5 的搜索结果页改由 {@code com.tencent.mtt.searchdirect} 渲染：结果被拆成
 * 若干 {@code SectionData}，每个 section 带一个 {@code SectionType}，广告卡片的
 * section 类型就是 {@code SectionType.AD}（DSP/品牌直达、H5 广告等）。
 * 商品推广卡也可能混在普通 section 的 row 里，所以同时过滤 row 上的 AD 标记。
 *
 * <p>挂载点是 {@code SectionListAdapter#G(List, Function0)}：它在提交给
 * RecyclerView 之前把 sections 展开成 row，是展示前最后一道统一闸门。
 * 把 AD section 整段拿掉，后面的结果自然上移，不会留下空白。
 */
final class SearchAdHooks {

    private static final String SECTION_ADAPTER =
            "com.tencent.mtt.searchdirect.core.list.SectionListAdapter";
    private static final String SEARCH_WEBVIEW =
            "com.tencent.mtt.searchresult.webview.SearchResultWebViewInternal";
    private static final String SECTION_TYPE_AD = "AD";

    private static long lastDiagAt;

    private SearchAdHooks() {
    }

    static void install(XposedModule module, ClassLoader cl) {
        Feature f = Feature.SEARCH_AD_BLOCK;
        try {
            Class<?> adapter = HookKit.findClass(module, f, cl, SECTION_ADAPTER);
            if (adapter == null) {
                return;
            }
            Method submit = HookKit.findByNameAndArity(module, f, adapter, "G", 2);
            if (submit == null) {
                return;
            }
            HookKit.install(module, f, "SectionListAdapter#G(搜索结果广告)", submit, chain -> {
                try {
                    Object arg = chain.getArg(0);
                    if (arg instanceof List) {
                        List<?> filtered = filterSections(module, f, (List<?>) arg);
                        Object[] args = chain.getArgs().toArray();
                        args[0] = filtered;
                        return chain.proceed(args);
                    }
                } catch (Throwable t) {
                    HookKit.error(module, f.id + " filter search sections error", t);
                }
                return chain.proceed();
            });
            installSogouPageFilter(module, cl, f);
            HookState.note(f, "搜索广告：SectionType.AD 区块 + 搜狗结果页广告卡过滤");
        } catch (Throwable t) {
            HookKit.error(module, f.id + " install aborted", t);
            HookState.note(f, "安装异常");
        }
    }

    /**
     * 搜狗结果页（m.sogou.com/web/...）里的品牌广告卡是服务端拼进 HTML 的，
     * 原生 hook 拦不到取数，只能在页面加载完成后做展示层过滤。
     * 这段 JS 只处理带「广告」角标的卡片：找到角标文本后向上找第一层
     * 宽高像卡片（高度 40~700px）、文本量有限的祖先，把它隐藏；
     * 并隐藏文本量同样有限的父容器，避免留下空白。其他搜索结果完全不动。
     * 用 MutationObserver 覆盖异步渲染，15 秒后自动断开，避免常驻开销。
     */
    private static void installSogouPageFilter(XposedModule module, ClassLoader cl, Feature f) {
        Class<?> webView = HookKit.findClassOptional(module, f, cl, SEARCH_WEBVIEW);
        if (webView == null) {
            return;
        }
        Method onFinished = HookKit.findByNameAndArity(module, f, webView, "onPageFinished", 2);
        if (onFinished == null) {
            return;
        }
        HookKit.install(module, f, "SearchResultWebViewInternal#onPageFinished(搜狗广告卡)",
                onFinished, chain -> {
                    Object result = chain.proceed();
                    try {
                        String url = String.valueOf(chain.getArg(1));
                        if (url != null && url.contains("sogou.com")) {
                            Object view = chain.getArg(0);
                            Method evaluate = view.getClass().getMethod(
                                    "evaluateJavascript", String.class, ValueCallback.class);
                            evaluate.invoke(view, SOGOU_AD_JS, null);
                            HookKit.hit(module, f, "注入搜狗结果页广告过滤");
                        }
                    } catch (Throwable t) {
                        HookKit.error(module, f.id + " inject sogou filter error", t);
                    }
                    return result;
                });
    }

    /** 只隐藏带「广告」角标的卡片；找不到角标时不做任何修改。 */
    private static final String SOGOU_AD_JS = "(function(){"
            + "if(location.hostname.indexOf('sogou.com')<0)return;"
            + "function hide(e){if(e&&e.style)e.style.setProperty('display','none','important');}"
            + "function scan(){"
            + "var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT,null,false),n;"
            + "while((n=w.nextNode())){"
            + "var t=(n.nodeValue||'').replace(/\\s+/g,'');"
            + "if(t!=='广告')continue;"
            + "var p=n.parentElement;"
            + "for(var j=0;j<8&&p&&p!==document.body;j++){"
            + "var r=p.getBoundingClientRect();"
            + "var txt=(p.innerText||'').length;"
            + "if(r.width>250&&r.height>40&&r.height<700&&txt<800){hide(p);"
            + "var q=p.parentElement;"
            + "if(q&&q!==document.body&&(q.innerText||'').length<600)hide(q);break;}"
            + "p=p.parentElement;}}}"
            + "try{scan();"
            + "var mo=new MutationObserver(function(){scan();});"
            + "mo.observe(document.body,{childList:true,subtree:true});"
            + "setTimeout(function(){mo.disconnect();},15000);}catch(e){}"
            + "})();";

    /**
     * 过滤 sections。只有 section 类型或 row 类型为 AD 时才动列表；
     * 其他 section 原样保留，避免影响搜索结果的排序与曝光上报。
     */
    private static List<?> filterSections(XposedModule module, Feature f, List<?> sections) {
        List<Object> kept = new ArrayList<>(sections.size());
        StringBuilder diag = new StringBuilder();
        int removedSections = 0;
        int removedRows = 0;

        for (Object section : sections) {
            if (section == null) {
                continue;
            }
            String sectionType = sectionType(section);
            List<?> rows = sectionRows(section);
            if (diag.length() > 0) {
                diag.append(", ");
            }
            diag.append(sectionType == null ? "?" : sectionType)
                    .append('=').append(rows == null ? 0 : rows.size());

            if (SECTION_TYPE_AD.equals(sectionType)) {
                removedSections++;
                removedRows += rows == null ? 0 : rows.size();
                logAdRows(module, rows);
                continue;
            }

            if (rows == null || rows.isEmpty()) {
                kept.add(section);
                continue;
            }

            List<Object> keptRows = null;
            for (Object row : rows) {
                if (row != null && SECTION_TYPE_AD.equals(rowType(row))) {
                    if (keptRows == null) {
                        keptRows = new ArrayList<>(rows.size());
                    }
                    removedRows++;
                    continue;
                }
                if (keptRows != null) {
                    keptRows.add(row);
                }
            }
            if (keptRows == null) {
                kept.add(section);
            } else if (!keptRows.isEmpty()) {
                Object rebuilt = rebuildSection(section, keptRows);
                kept.add(rebuilt == null ? section : rebuilt);
            }
            // 整段 row 都是广告时直接丢弃 section，避免留下标题/空白。
        }

        logDiagnostics(module, diag);
        if (removedSections > 0 || removedRows > 0) {
            HookKit.hit(module, f, "移除搜索广告 section=" + removedSections
                    + " row=" + removedRows + " [" + diag + "]");
        }
        return kept;
    }

    private static void logAdRows(XposedModule module, List<?> rows) {
        if (rows == null) {
            return;
        }
        for (Object row : rows) {
            String snippet = payloadSnippet(row);
            if (snippet != null && snippet.length() > 0) {
                HookKit.info(module, "AD-15 ad row payload " + snippet);
            }
        }
    }

    /** 每 2 秒最多记录一次搜索结果区块构成，便于新版本排查广告去了哪个 section。 */
    private static void logDiagnostics(XposedModule module, StringBuilder diag) {
        long now = SystemClock.elapsedRealtime();
        if (now - lastDiagAt < 2000) {
            return;
        }
        lastDiagAt = now;
        HookKit.info(module, "AD-15 search sections [" + diag + "]");
    }

    private static String sectionType(Object section) {
        try {
            Method m = section.getClass().getMethod("b");
            Object value = m.invoke(section);
            return value == null ? null : String.valueOf(value);
        } catch (Throwable t) {
            return null;
        }
    }

    private static List<?> sectionRows(Object section) {
        try {
            Method m = section.getClass().getMethod("a");
            Object value = m.invoke(section);
            return value instanceof List ? (List<?>) value : null;
        } catch (Throwable t) {
            return null;
        }
    }

    private static String rowType(Object row) {
        try {
            Field field = row.getClass().getField("b");
            Object value = field.get(row);
            return value == null ? null : String.valueOf(value);
        } catch (Throwable t) {
            return null;
        }
    }

    private static String payloadSnippet(Object row) {
        try {
            Method payload = row.getClass().getMethod("e");
            Object value = payload.invoke(row);
            if (value == null) {
                return null;
            }
            Method json = value.getClass().getMethod("a");
            Object text = json.invoke(value);
            if (!(text instanceof String)) {
                return null;
            }
            String s = (String) text;
            return s.length() > 160 ? s.substring(0, 160) : s;
        } catch (Throwable t) {
            return null;
        }
    }

    /** 重建 SectionData(type, rows, payload)，用于剔除普通 section 里的广告 row。 */
    private static Object rebuildSection(Object section, List<Object> rows) {
        try {
            Object type = section.getClass().getMethod("b").invoke(section);
            Object payload;
            try {
                payload = section.getClass().getField("c").get(section);
            } catch (Throwable ignored) {
                payload = null;
            }
            for (Constructor<?> ctor : section.getClass().getConstructors()) {
                Class<?>[] params = ctor.getParameterTypes();
                if (params.length == 3 && params[0].isEnum()) {
                    return ctor.newInstance(type, rows, payload);
                }
            }
        } catch (Throwable ignored) {
            // 重建失败时保留原 section：只影响这一段的 row 级过滤，不影响其他功能。
        }
        return null;
    }
}
