# 历史契约

此目录保存已经被代码生成契约取代的历史 OpenAPI 文件，仅用于对照，不应作为当前实现的依据。

- `openapi-user-v1.8.3.yaml`：冻结在「岗位决策三态（v1.14）之前」，缺少最多 3 份简历的 `/resume/resumes` 系列接口，也缺少岗位决策收敛与移除取消暂存的改动。

当前接口契约以运行中的 `/v3/api-docs` 为准，仓库内的快照见 `docs/contracts/openapi-user.json`（用 `docs/tools/export-api-contract.ps1` 刷新），面向人的逐接口说明见 `docs/OfferDesk-接口文档-*.docx`。
