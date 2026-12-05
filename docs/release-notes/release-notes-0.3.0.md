# QuietQQliu 0.3.0

面向 QQ浏览器 Android（`com.tencent.mtt`）的 LSPosed 去广告模块，适配
**20.8.5.5057（versionCode 20850501）**。

## 本版内容

- 适配 QQ浏览器 20.8.5.5057：
  - AD-01 开屏 AMS 适配器方法整体换名/改参数，更新为
    `AmsSplashAdkImpl#H/I/P/c/b/d/u/v/O/Q`，并修复事件参数
    `t/1`、`E/1`、`L/0`、`F/1`、`M/0` 的兼容性；
  - AD-05 听书 NVF 广告逻辑更新为 `AdVideoLogic#R1/T1/n2/o2`、
    `AdBlockLogic#y1/f2/e2/a2`；
  - 版本门禁更新为 20.8.5.5057 / 20850501。
- 新增 **AD-15 搜索结果广告**：
  - 过滤 searchdirect 的 `SectionType.AD` 区块；
  - 搜狗结果页（`m.sogou.com/web/...`）中带「广告」角标的品牌广告卡
    在页面加载后做展示层移除，其他搜索结果不动；
  - 设置页新增「搜索结果广告」开关（`ad_search`，默认开启）。
- 全量重新校验 117 条锚点，必需锚点 0 缺失。
- 发布附件调整为 **APK + SHA256SUMS** 两项。

## 安装

1. 安装 APK；
2. 在支持 libxposed API 102 的 LSPosed / NPatch 中启用模块；
3. 作用域勾选 **QQ浏览器（`com.tencent.mtt`）**；
4. 强制停止 QQ浏览器后重新打开。

## 说明

- 适配基线为 20.8.5.5057；其他版本可能因类名/接口漂移导致部分 hook 失效，
  失败会 fail-open，不会导致宿主崩溃。
- 搜狗结果页的广告卡由服务端 HTML 下发，AD-15 只做展示层过滤；
  页面结构大改时可能不命中，但不影响搜索本身。
- 本项目仅用于学习研究与个人设备，与腾讯官方无任何关联。
