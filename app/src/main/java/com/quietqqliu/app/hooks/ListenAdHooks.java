package com.quietqqliu.app.hooks;

import com.quietqqliu.app.Feature;
import com.quietqqliu.app.HookState;

import java.lang.reflect.Method;

import io.github.libxposed.api.XposedModule;

/**
 * AD-05 听书广告（QQ浏览器 20.8.5.5057）。
 *
 * <p>听书页基于 NVF 短视频信息流框架，广告通过
 * {@code com.tencent.mtt.nvf.business.ad.NVFAdHolder} 绑定到页面组件，
 * 由 {@code AdVideoLogic} 驱动播放/倒计时。小说内的音频广告还会经过
 * NovelAdManager，已由 AD-04 一并拦截。
 *
 * <p>策略：跳过 NVF 广告 holder 的数据绑定与视频广告逻辑；听书内容、
 * 播放控制与进度不受影响。
 */
final class ListenAdHooks {

    private static final String AD_HOLDER =
            "com.tencent.mtt.nvf.business.ad.NVFAdHolder";
    private static final String AD_VIDEO_LOGIC =
            "com.tencent.mtt.nvf.business.ad.logic.AdVideoLogic";
    private static final String AD_BLOCK_LOGIC =
            "com.tencent.mtt.nvf.business.ad.logic.AdBlockLogic";

    private ListenAdHooks() {
    }

    static void install(XposedModule module, ClassLoader cl) {
        Feature f = Feature.LISTEN_AD_FILTER;
        try {
            Class<?> holder = HookKit.findClass(module, f, cl, AD_HOLDER);
            if (holder != null) {
                skip(module, f, holder, "z", 5, "NVFAdHolder#z(绑定广告)");
                skip(module, f, holder, "L", 1, "NVFAdHolder#L");
                skip(module, f, holder, "N", 1, "NVFAdHolder#N");
            }

            Class<?> video = HookKit.findClassOptional(module, f, cl, AD_VIDEO_LOGIC);
            if (video != null) {
                // 20.8.5：R1(onUpdateComponent) 是广告绑定入口，T1/n2/o2 是广告预加载。
                skip(module, f, video, "R1", 1, "AdVideoLogic#R1(广告绑定)");
                skip(module, f, video, "T1", 2, "AdVideoLogic#T1(广告预加载)");
                skip(module, f, video, "n2", 2, "AdVideoLogic#n2(广告预加载)");
                skip(module, f, video, "o2", 2, "AdVideoLogic#o2(广告预加载)");
            }

            Class<?> block = HookKit.findClassOptional(module, f, cl, AD_BLOCK_LOGIC);
            if (block != null) {
                // 20.8.5：y1(onActive)、f2(startBlock)、e2/a2 是广告遮挡/输入锁入口。
                skip(module, f, block, "y1", 0, "AdBlockLogic#y1(开始遮挡)");
                skip(module, f, block, "f2", 1, "AdBlockLogic#f2(startBlock)");
                skip(module, f, block, "e2", 0, "AdBlockLogic#e2(jumpAfterHandle)");
                skip(module, f, block, "a2", 0, "AdBlockLogic#a2(blockSliceHandle)");
            }

            HookState.note(f, "听书：NVFAdHolder + AdVideoLogic");
        } catch (Throwable t) {
            HookKit.error(module, f.id + " install aborted", t);
            HookState.note(f, "安装异常");
        }
    }

    private static void skip(XposedModule module, Feature f, Class<?> cls,
                             String name, int arity, String label) {
        Method m = HookKit.findByNameAndArity(module, f, cls, name, arity);
        HookKit.install(module, f, label, m,
                HookKit.skipVoid(module, f, label + " skipped"));
    }
}
