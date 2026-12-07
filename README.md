# WGConnect

**Smart WireGuard® VPN client for Android with automatic trusted Wi-Fi & cellular switching.**  
**安全なWi-Fiとモバイル回線を自動判別してVPNを自動接続・切断するAndroid向けWireGuard®クライアント**

WGConnect monitors your network transitions in the background and automatically connects or disconnects your WireGuard® VPN tunnel based on whether you are on a registered "Trusted Wi-Fi" or an untrusted network.

WGConnectは、自宅などの「安全なWi-Fi」と外出先の回線を自動で判別し、バックグラウンドでVPNの接続・切断を制御するAndroid向けWireGuard®クライアントです。

---

## Features / 主な機能
- **Smart Auto-Connect & Disconnect / 自動VPN接続・切断**  
  Automatically enables VPN on cellular data or untrusted public Wi-Fi, and disconnects on your registered Trusted Wi-Fi.  
  モバイルデータ通信や未登録のフリーWi-Fiでは自動でVPNをオンにし、登録済みの「安全なWi-Fi」では自動でオフにします。
- **Strict Trusted Wi-Fi Verification / 厳格な安全Wi-Fi判定**  
  Matches both SSID and BSSID (access point MAC address) to prevent spoofing.  
  Wi-Fi名（SSID）だけでなくアクセスポイント固有のBSSIDも照合し、同名Wi-Fiによるなりすましを防止します。
- **Safe Pause & Auto-Resume / 安全な一時停止と自動再開*  
  Pause VPN with one tap—automatically resumes protection when your network changes.  
  一時停止ボタンをワンタップすることでVPNを一時停止し、次に回線が切り替わったタイミングで自動的にVPN保護を再開します。
- **Error-Proof Tunnel Setup / 設定内容を壊さないトンネル登録**  
  Import `.conf` files or paste configurations directly with protected `[Interface]` and `[Peer]` structure.  
  `.conf`ファイルの読み込みやテキスト一括貼り付けに対応。必須内容だけを入力するため、誤操作による構文エラーを防ぎます。
- **Split Tunneling (Excluded Apps) / 除外アプリ設定**  
  Easily select apps to bypass the VPN.  
  特定のアプリだけVPNを通さず通常回線で通信させる設定が簡単にできます。
- **Zero Data Collection / 完全ローカル動作・データ収集ゼロ**  
  No ads, no analytics, and no external servers.  
  広告やアクセス解析は一切含まず、秘密鍵や設定情報が外部サーバーへ送信されることはありません。

## Download / ダウンロード

### Obtainium (Automatic Updates / 自動アップデート対応)

You can install WGConnect and receive automatic updates directly from GitHub Releases using [Obtainium](https://github.com/ImranR98/Obtainium).  
[Obtainium](https://github.com/ImranR98/Obtainium) を使うと、GitHub Releases から直接アプリをインストールし、新しいバージョンの通知・アップデートを受け取ることができます。

[<img src="https://raw.githubusercontent.com/ImranR98/Obtainium/main/assets/graphics/badge_obtainium.png" alt="Get it on Obtainium" height="54">](https://apps.obtainium.imranr.dev/redirect.html?r=obtainium%3A%2F%2Fadd%2Fhttps%3A%2F%2Fgithub.com%2FsuemuneK%2FWGConnect)

1. Install **Obtainium** on your Android device. / Android 端末に **Obtainium** をインストールします。
2. Tap the **Get it on Obtainium** badge above (or add `https://github.com/suemuneK/WGConnect` manually). / 上の **Get it on Obtainium** バッジをタップします（または `https://github.com/suemuneK/WGConnect` を手動追加します）。
3. Tap **Add** and then **Install**. / **追加（Add）** を押し、**インストール（Install）** をタップします。

### Manual APK Download / APK を手動でダウンロード

Download the latest APK from the [Releases](https://github.com/suemunek/WGConnect/releases) page.  
最新のAPKファイルは [Releases](https://github.com/suemunek/WGConnect/releases) ページからダウンロードできます。

## Privacy Policy / プライバシーポリシー
- [Privacy Policy](https://suemunek.github.io/wgconnect-privacy/)

---
*Note: WGConnect is an independent third-party client application and requires your own WireGuard® server configuration (.conf). "WireGuard" is a registered trademark of Jason A. Donenfeld.*  
*注記: 本アプリはサードパーティ製のWireGuard®クライアントです。ご利用にはご自身で用意されたWireGuardサーバーの設定情報（.conf）が必要です。「WireGuard」はJason A. Donenfeld氏の登録商標です。*
