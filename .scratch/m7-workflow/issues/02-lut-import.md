# 02 · .cube LUT 导入/管理

> Status: code-complete（待真机；核心 6 测试全绿）
> 上游：`.scratch/m7-workflow/spec.md`、`docs/SPEC-Lumina.md` §3.5、`CubeParser`

## 范围

- 新增 `work/LutLibrary.kt`：管理应用私有 `files/luts/` 下的用户 LUT；导入时复制 + `CubeParser` 校验 + 写索引。
- SAF `OpenDocument` 入口：滤镜台"我的导入"空态可点导入；支持删除用户 LUT。
- `FilterCatalog` 合并内置与用户 LUT；用户 LUT 归入"我的导入"分类。
- 不做云同步、不做 LUT 编辑。

## 验收

- [x] 单测：导入合法 `.cube` 成功、1D/坏档失败且不落盘；重名加后缀不覆盖；删除只允许 `luts/` 子树（6 例）。
- [ ] 真机：从文件管理器选一支 `.cube`，出现在"我的导入"，可套用、可保存 Work；删除后消失。
- [x] 现有内置滤镜与 `FilterStudio` 行为不回归（285 测试全绿）。

## Evidence

- `LutLibraryTest` 6/6；`FilterStudio` 增加"＋ 导入"入口与选中导入 LUT 后的"删除这支 LUT"。
- 导入后自动刷新目录、切到"我的导入"、选中并渲染缩略图。

## Out of Scope

- LUT 在线市场 / 云同步
- 1D LUT（`CubeParser` 明确拒收）
