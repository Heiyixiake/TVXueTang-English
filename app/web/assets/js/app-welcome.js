// 首启欢迎页（严格 ES5，兼容 Android 5/6 老旧 WebView）
// 只在首次启动由 WelcomeActivity 加载 #/welcome 时展示：
// 右侧二维码指向本仓库固定 Release 的家长端 APK 直链，左侧三个入口直接调原生桥。
(function () {
  'use strict';
  var app = window.SOTVApp;
  var $ = app.$;
  var T = function (k, p) { return window.SOTV_T ? window.SOTV_T(k, p) : k; };

  function renderQr() {
    var box = $('welcomeQr');
    if (!box) return;
    var url = app.nativeCall('parentApkUrl') || '';
    if ($('welcomeQrUrl')) $('welcomeQrUrl').textContent = url ? T('welcome.downloadUrl', { url: url }) : '';
    var backup = app.nativeCall('parentApkUrlBackup') || '';
    if ($('welcomeQrBackup')) $('welcomeQrBackup').textContent = backup ? T('welcome.backupUrl', { url: backup }) : '';
    if (!url) { box.textContent = T('welcome.noQr'); return; }
    try {
      var qr = window.qrcode(0, 'M');
      qr.addData(url);
      qr.make();
      box.innerHTML = qr.createImgTag(6, 6);
    } catch (e) {
      box.textContent = url;
    }
  }

  function welcome() {
    app.show('welcome');
    renderQr();
    app.focusDefault();
  }

  function startStudy() { app.nativeCall('welcomeStartStudy'); }
  function openPermissions() { app.nativeCall('welcomePermissions'); }
  function exitToDesktop() { app.nativeCall('welcomeExit'); }

  app.welcome = welcome;
  app.welcomeStartStudy = startStudy;
  app.welcomeOpenPermissions = openPermissions;
  app.welcomeExit = exitToDesktop;
})();
