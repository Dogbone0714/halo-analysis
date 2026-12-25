# Halo 部落格分析外掛

在 [Halo](https://www.halo.run) 後台直接看部落格的流量、讀者與文章表現，並依資料提供發展與寫作建議。介面為台灣正體中文，時間一律使用台灣時間。資料只存在自己的主機，不會送到外部服務。

![總覽頁：成長曲線、閱讀漏斗、內容金字塔與發文頻率](docs/images/overview.png)

> 本頁截圖取自 Halo 2.28.1 的實際畫面，**內容都是示範資料**，IP 使用文件專用網段。

## 介面

### 讀者與來源

可辨識 Google、Facebook、LINE、Threads、Dcard、PTT 與 AI 助理等來源，並顯示裝置、熱門時段與地區。

![讀者與來源頁（示範資料）](docs/images/audience.png)

### 文章表現

每篇文章的瀏覽、訪客、讀完率、停留時間與互動，可排序與搜尋。

![文章表現頁（示範資料）](docs/images/posts.png)

### 發展建議

每一則建議都附上依據與相關文章。資料不足時會說明還缺多少，不會硬給結論。

![發展建議頁（示範資料）](docs/images/advice.png)

### 寫作檢查

檢查已發布的文章或貼上的草稿：標題長度、摘要、結構、圖片、連結與台灣用語。

![寫作檢查頁（示範資料）](docs/images/draft.png)

### 訪客紀錄

查看訪客 IP、裝置與來源，並可排除特定訪客、IP 或網段。只有超級管理員看得到。

![訪客紀錄頁（示範資料）](docs/images/visitors.png)

### MCP 串接

查看 AI 可用的工具，並試用其他外掛提供的唯讀工具。

![MCP 串接頁（示範資料）](docs/images/mcp.png)

### 深色模式與手機

| 深色模式 | 手機 |
| --- | --- |
| <img src="docs/images/dark.png" alt="深色模式（示範資料）" width="640"> | <img src="docs/images/mobile.png" alt="手機版（示範資料）" width="200"> |

## 圖表怎麼看

| 圖表 | 說明 |
| --- | --- |
| 成長曲線 | 每日瀏覽與訪客、累計瀏覽、累計文章數，可切換今天、7、30、90 天與一年 |
| 閱讀漏斗 | 進站 → 點開文章 → 讀到一半 → 讀完 → 繼續看或互動，並標出流失最多的一步 |
| 內容金字塔 | 依瀏覽把文章分成爆紅（前 10%）、穩定（接下來 30%）、待加強（其餘 60%） |

名詞定義：

- **造訪**：同一位訪客的連續瀏覽，中斷超過 30 分鐘算新的一次。
- **讀完**：看到文章結尾，且停留 10 秒以上。
- 發布未滿 14 天的文章不列入金字塔與分類比較，避免和舊文不公平地比較。
- 開始統計未滿 30 天時，金字塔會先使用 Halo 內建的累計瀏覽數。

## 安裝

需求：Halo **2.28 以上**（已在 2.28.1 實機測試）。

1. 到 [Releases](https://github.com/dogbone0714/halo-analysis/releases) 下載 `plugin-blog-analysis-x.y.z.jar`（或自行建置，見下方）
2. Halo 後台 →「外掛」→「安裝」→ 上傳 jar 並啟用
3. 後台選單會出現「部落格分析」

流量、來源與漏斗**從安裝後開始累積**，無法補回過去的紀錄。文章數、發文頻率與 Halo 內建的累計瀏覽數則安裝後就能看到。

## 哪些瀏覽不計入

- **自己**：登入後台的帳號瀏覽前台時不計入，並會記住那個瀏覽器，登出後也不計入。
- **自己的其他裝置**：用該裝置開啟部落格，在網址後加上 `?analysis=off`；改成 `?analysis=on` 可恢復。也可以在「訪客紀錄」排除 IP 或網段。
- **爬蟲**：依瀏覽器識別字串排除搜尋引擎、AI 爬蟲、監測服務與常見程式工具。刻意偽裝成一般瀏覽器的程式無法完全排除，可再用 IP 排除。

## Cookie、IP 與個人資料

為了準確辨識訪客，外掛會使用第一方 Cookie 並儲存 IP：

| 項目 | 用途 | 保存期限 |
| --- | --- | --- |
| Cookie `blog_analysis_vid` | 辨識同一個瀏覽器 | 400 天 |
| Cookie `blog_analysis_ignore` | 記住不要統計這個瀏覽器 | 400 天 |
| IP 位址 | 查看與排除訪客 | 預設 180 天，可在設定調整，填 0 為永久 |

**IP 屬於個人資料，請在網站的隱私權政策告知讀者。**「訪客紀錄」頁提供可複製的聲明範本，僅供參考，不是法律意見。

- IP 只有超級管理員在「訪客紀錄」看得到，不會出現在報表或 MCP 工具。
- 網站使用 Cloudflare 時會自動讀取訪客的真實 IP；如果放在其他反向代理後面，請確認代理有傳送 `X-Forwarded-For`。
- 要讓其他帳號查看報表，可在角色中勾選「查看部落格分析」，該權限不含訪客紀錄。

紀錄存放在 Halo 工作目錄的 `blog-analysis/`，會一起包含在 Halo 備份中。備份檔因此也含有訪客 IP，請妥善保管。

## 與官方 MCP Server 互相調用

搭配 Halo 官方 [MCP Server](https://github.com/halo-dev/plugin-mcp-server) 外掛 1.3.0 以上。未安裝或停用時，其他功能不受影響。

### AI 呼叫本外掛

以下工具全部唯讀：

| 工具名稱 | 用途 |
| --- | --- |
| `blog-analysis__get_overview` | 流量總覽與前期比較 |
| `blog-analysis__get_trends` | 成長曲線、發文頻率與熱門時段 |
| `blog-analysis__get_reading_funnel` | 閱讀漏斗 |
| `blog-analysis__get_content_pyramid` | 內容金字塔 |
| `blog-analysis__list_post_performance` | 每篇文章、分類與標籤的表現 |
| `blog-analysis__get_writing_suggestions` | 發展與寫作建議 |
| `blog-analysis__check_draft` | 檢查草稿或已發布的文章 |
| `blog-analysis__list_linked_tools` | 列出其他外掛提供的工具 |

設定方式：Halo 後台 → **工具 → MCP 服務** → 編輯存取金鑰，勾選上面的工具並儲存。新工具不會自動加入既有金鑰（允許全部工具的金鑰除外）。

同一把金鑰的工具可以由 AI 串起來用，例如：

> 「找出讀完率最低的文章，幫我改寫開頭。」→ `list_post_performance` → 內建的 `halo_get_post` → `check_draft` → `halo_update_post`

### 本外掛呼叫其他外掛

安裝下列外掛後，建議內容會自動結合它們的工具：

| 外掛 | 結合的功能 |
| --- | --- |
| [台灣在地化](https://github.com/dogbone0714/halo-taiwanization) | 檢查標題與草稿的台灣用語 |
| 系列導讀（`series-guide`） | 找出超過 60 天沒有新文章的系列 |
| 資料時效提醒（`data-freshness-alert`） | 找出需要重新確認內容的文章 |

其他外掛的唯讀工具也可以在「MCP 串接」頁試用。會修改資料的工具一律不由本外掛呼叫。

**限制**：MCP Server 內建的 `halo_*` 工具沒有開放給其他外掛呼叫，因此本外掛直接使用 Halo 的資料；AI 則可以同時使用兩邊的工具。

## 目前限制

- 讀者停用 JavaScript 或使用會阻擋統計的擴充功能時，不會被計入。
- 換裝置、換瀏覽器或清除 Cookie 會算成新訪客。
- 國家或地區由 Cloudflare 提供，沒有使用 Cloudflare 時不會顯示。
- 建議由固定規則計算，不使用 AI。

## 自行建置

需求：JDK 21。Node.js 與 pnpm 會在建置時自動下載。

```bash
./gradlew build
```

產出的外掛位於 `build/libs/plugin-blog-analysis-<版本>.jar`。

## 專案結構

```
src/main/java/run/halo/bloganalysis/
├── track/       前台統計、來源與裝置辨識、排除規則
├── store/       瀏覽紀錄與排除名單的儲存
├── analytics/   報表、建議與寫作檢查
├── console/     後台 API
└── mcp/         MCP 工具與外掛間的呼叫
ui/              後台介面（Vue 3）
```

## 授權

[GPL-3.0](LICENSE)
