# CurseForge 发布

和 Modrinth 一样，CurseForge 的上传也走一个 PowerShell 脚本 + 一个 GitHub Actions 工作流，
不在仓库里放任何 token。

## 一次性配置

1. 在 CurseForge 项目页拿 **API token**（Project -> Settings -> API tokens）；
2. 在 GitHub 仓库加两个 secret：

| Secret | 值 |
| --- | --- |
| `CURSEFORGE_TOKEN` | 上面那个 token |
| `CURSEFORGE_PROJECT_ID` | 项目页 URL 里的数字 id |

## 本地试跑

```powershell
$env:CURSEFORGE_TOKEN = '...'
$env:CURSEFORGE_PROJECT_ID = '123456'
.\tools\curseforge.ps1 -DryRun        # 只打印每个 jar 会上的 loader/URL
.\tools\curseforge.ps1                # 真上传
```

参数也可以走环境变量：`CURSEFORGE_RELEASE_DIR`、`CURSEFORGE_RELEASE_TYPE`、
`CURSEFORGE_GAME_VERSION`。

## CI

`.github/workflows/curseforge.yml`：

- 触发：GitHub Release 发布（`release: published`）或手动 `workflow_dispatch`；
- 从 Release 附件下载三个 jar；
- 按文件名判断 loader（fabric / forge / 其余为 neoforge），分别用
  `gameVersion=1.21.1` + `gameVersion=<loader>` 上传；
- 默认 `release_type=beta`（`dev-x` 版本不要标 release）。

## 版本与命名

- 版本号来自 `gradle.properties` 的 `mod_version`；
- 文件名里带 loader 和 MC 版本（例如 `uniyaml-forge-1.21.1-21.1.1-dev-2.jar`），CF 不要求改名；
- 同一版本号重复上传 CF 会报冲突，需要先删旧文件或抬版本号。

## 和 Modrinth 的区别

| 项 | Modrinth | CurseForge |
| --- | --- | --- |
| 上传接口 | v2 REST | 旧版 upload 接口（`X-Api-Token`） |
| loader 元数据 | `loaders` 字段 | 重复的 `gameVersion` 查询参数 |
| 发布类型 | release / beta / alpha | 同左 |
| 已有工作流 | `tools/modrinth.ps1` | `tools/curseforge.ps1` |
