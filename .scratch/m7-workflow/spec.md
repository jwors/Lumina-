# M7 · 素材工作流（NEF 预览 / LUT 导入 / 智能选片）

> Status: code-complete（2026-12-09；待真机验收）
> 上游：`docs/SPEC-Lumina.md` §3.1/§3.2/§3.5、`GLOSSARY.md`（Master / Ingest / Filter / LUT）、ADR-0002/0004
> 参考：用户 2026-12-09 拍板，先做三个 P0

## Problem Statement

现有链路已经能 USB 全量 Ingest、图库浏览、配方执行、滤镜台、WebDAV 备份与 Wi-Fi 遥控/拍后回传。但三个高频缺口明显：

1. RAW（NEF）在图库里只是"RAW 胶片框"，看不到内容，必须先生成 Work；
2. 滤镜台有"我的导入"入口但 `.cube` 导入还没做，滤镜库只能用内置 LUT；
3. 选片只有逐个勾选，没有清晰度/相似组辅助，徒步一天几百张时最耗时。

## Solution

- **01 NEF 内嵌预览**：从 NEF 的 TIFF/IFD 中抽出相机写入的 JPEG 预览，作为缩略图/查看器/分享预览；不改 Master、不做 RAW 显影。无预览时保留"RAW 胶片框"兜底。
- **02 .cube LUT 导入**：SAF 选 `.cube` → 复制到应用私有 LUT 目录 → `CubeParser` 校验 → 进入"我的导入"分类；支持删除；不改 Master。
- **03 智能选片**：对选中/全库 JPEG 做本地清晰度评分 + 相似组聚类，每组保留最清晰一张，过滤明显模糊；结果直接映射到现有勾选，可撤销。纯本地，不调 LLM，不重新启用自动标注/文案。

## Decisions

- NEF 只取**内嵌 JPEG 预览**，不引 LibRaw、不做 RAW 显影；预览缺失时回退现有占位。
- LUT 导入只接受 3D `.cube`（`CubeParser` 已支持的范围），1D 档明确报错；文件复制后才入目录，解析失败不落库。
- 智能选片是**辅助而非自动删除**：只改变勾选状态，用户可"取消全选"或手动补选；不做不可逆删除。
- 相似组阈值/清晰度阈值先给保守默认值，后续按真机样片调；算法核心纯 JVM 可测。
- 三个功能都不新增危险权限；LUT 走 SAF，选片只读本地 Master。

## Acceptance

- [x] `:app:testDebugUnitTest` 全绿（285 测试，0 失败；新增 NEF 27 / LUT 6 / Culling 10）。
- [x] `:app:assembleDebug` 成功（APK 2026-12-09 23:00）。
- [ ] 真机：NEF 在缩略图/查看器可见；导入一支 `.cube` 后能套用并保存 Work；图库"智能选片"能收敛相似/重复张并保留每组最清晰一张，且可撤销。
- [x] 模糊阈值默认关闭，待真机样片标定；不在本里程碑硬编码误杀阈值。
- [ ] 双轴 review（Standards / Spec）findings 闭环；提交引用票号。
