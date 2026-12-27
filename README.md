# 復古音樂播放器（Android）

繁體中文、Classic 復古播放清單風格的 Android Studio 原始碼專案。使用 Kotlin、AndroidX Media3 / ExoPlayer。

## 已包含功能
- Media3 ExoPlayer 播放核心與 MediaSessionService 背景播放服務
- 透過 MediaStore 掃描本機音樂、歌曲清單及基本播放控制
- 播放／暫停、上一首／下一首、進度拖曳、音量及隨機選曲
- M3U 播放清單匯入與匯出（匯入時以本機媒體庫檔名／URI 對應）
- 基本 CUE 解析：FILE、TRACK、TITLE、PERFORMER、INDEX 01；以 75 frames/sec 換算時間並套用音軌裁切
- 20 個頻率位置的 EQ 操作介面，映射至 Android 裝置實際提供的 Equalizer 頻帶
- ExoPlayer 音訊焦點管理；耳機拔除或音訊輸出變得嘈雜時自動暫停
- 已補上 MediaStore 與系統音訊設定所需的程式匯入／權限宣告
- 深色 Classic 風格、繁體中文介面

## 建置方式
1. 安裝 Android Studio（建議最新版）及 JDK 17。
2. 解壓縮專案，使用 Android Studio 開啟 `RetroMusicPlayer` 資料夾。
3. 等待 Gradle Sync 完成。
4. 連接 Android 手機或建立模擬器，按 Run 測試。
5. 產生 APK：`Build > Build Bundle(s) / APK(s) > Build APK(s)`。

## 重要限制與測試說明
- 此交付物是 Android Studio 原始碼專案，不是已簽署 APK；目前執行環境沒有 Android SDK、Gradle 指令或 Gradle Wrapper，因此尚未完成 Android 編譯及真機測試。此次先完成原始碼靜態檢查並修正 MediaStore 匯入與 MODIFY_AUDIO_SETTINGS 權限宣告。
- EQ 畫面提供 20 個頻率控制位置，但 Android 系統 Equalizer 的實際頻帶數由裝置／音效 HAL 決定；多個控制位置可能映射至同一實際頻帶，並非保證 20 個獨立 DSP 濾波器。
- CUE 支援常見單檔／多檔 FILE、TRACK、TITLE、PERFORMER、INDEX 01 基本欄位；需先掃描音樂庫，並確保 CUE 的 FILE 檔名與媒體庫顯示檔名相符。複雜編碼、PREGAP、INDEX 00、非標準 CUE 格式仍需擴充測試。
- M3U 匯出使用本機 Content URI；其他裝置或播放器未必能解析這些 URI。匯入會嘗試以 URI 或檔名對應已掃描的本機歌曲。
- 原始完整規格中的 APE、WV、MOD、MO3、IT、S3M、XM、DSF、DFF、TTA、MPC、AIFF 等格式仍需額外解碼器及授權／ABI 整合。
- OpenSL／AAudio 輸出選擇、多聲道下混、網路電台、SMB、WebDAV、FTP、Android Auto、標籤編輯、ReplayGain、淡入淡出、播放統計、鈴聲註冊、桌面／鎖屏小工具等尚未完成。

建議先在 Android Studio 執行 Gradle Sync、Build，再以實際手機驗證本機掃描、M3U、CUE、EQ、通知及背景播放行為。
