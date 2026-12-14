# 01 · NEF 内嵌 JPEG 预览

> Status: code-complete（待真机；合成 TIFF 27 测试全绿）
> 上游：`.scratch/m7-workflow/spec.md`、`docs/SPEC-Lumina.md` §3.2

## 范围

- 新增 `raw/NefPreview.kt`：解析 NEF（TIFF/IFD）中的嵌入 JPEG 预览，返回 `ByteArray` 或 `Bitmap`。
- 只在图库缩略图 / 查看器 / 分享预览使用；**不改 Master 文件**。
- 优先取相机写入的较大 JPEG 预览；没有预览返回 null，UI 保留"RAW 胶片框"。
- 解析结果走现有 `ThumbCache`，避免重复解码。

## 验收

- [x] 单测：最小合成 TIFF（含 JPEG 片段）能抽出正确字节；无预览/坏 IFD 返回 null 不崩（27 例）。
- [ ] 真机：拍一张 NEF（或现有 NEF Master）在图库显示预览；点开查看器可见；JPEG 路径行为不变。
- [x] 内存：缩略图按目标尺寸采样；NEF 抽取串行化，避免首屏并发 OOM。

## Evidence

- `NefPreviewTest` 27/27；覆盖 LE/BE、next-IFD、SubIFDs、ExifIFD、最大候选、坏偏移/长度、坏 SOI/EOI、截断、拷贝隔离、File 入口。
- `ThumbDecode.sampled` 对 `.nef/.nrw` 走 `NefPreview`；`GalleryCell`/`ViewerImage`/分享预览已接入，失败显示"RAW 无内嵌预览"而不是无限转圈。
- 仓库没有真实 NEF 样片，真机项待验收。

## Out of Scope

- LibRaw / RAW 显影 / 色彩解码
- NEF 分享原图
