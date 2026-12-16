export type CheckLevel='ok'|'warn'|'unknown';

export interface KeepAliveCheck{
 id:string;
 title:string;
 level:CheckLevel;
 detail:string;
}

export interface KeepAliveSummary{
 level:CheckLevel;
 text:string;
 problems:number;
 pending:number;
}

export interface DebugStatus{
 usb:boolean;
 developer:boolean;
}

const VIA:Record<string,string>={boot:'boot broadcast',accessibility:'accessibility service',job:'scheduled job',update:'app update',app:'manual launch'};

function item(id:string,title:string,level:CheckLevel,detail:string):KeepAliveCheck{return{id,title,level,detail};}

function startedText(a:any):string{
 const via=VIA[a?.via]||a?.via||'';
 const seconds=Number(a?.startedAfterSeconds);
 const when=Number.isFinite(seconds)&&seconds>=0?(seconds<60?`${seconds} s`:`${Math.round(seconds/60)} min`):'';
 if(when)return `Started ${when} after boot${via?` (${via})`:''}`;
 return via?`Started by ${via}`:'Started after boot';
}

export function keepAliveChecks(device:any):KeepAliveCheck[]{
 if(!device)return[];
 const monitor=device.monitor||{},keepalive=device.keepalive||{},autostart=device.autostart||{};
 const tv=device.flavor==='tv';
 const checks:KeepAliveCheck[]=[];

 const lastTick=Number(monitor.lastTickSeconds);
 if(!monitor.service){
  checks.push(item('service','Guard service','warn','The service is not running. Open the app again; if it keeps dropping, allow auto-start and background running using the brand steps below.'));
 }else if(Number.isFinite(lastTick)&&lastTick>10){
  checks.push(item('service','Guard service','warn',`The service is running but its heartbeat stopped ${lastTick} s ago, so it may be frozen by the system. Open the app again or reboot the device.`));
 }else{
  checks.push(item('service','Guard service','ok',Number.isFinite(lastTick)&&lastTick>=0?`Running, last checked ${lastTick} s ago`:'Running'));
 }

 checks.push(item('overlay','Display over other apps',monitor.overlay?'ok':'warn',
  monitor.overlay?'Can show learning reminders':'No overlay permission; the learning page may not pop up when time is up'));

 if(monitor.usage){
  checks.push(item('usage','Usage access','ok','Can measure how long other apps are used'));
 }else if(monitor.accessibility){
  checks.push(item('usage','Usage access','ok','Usage access is off; the accessibility service is used instead'));
 }else{
  checks.push(item('usage','Usage access','warn','Without usage access or accessibility, other apps\' usage time cannot be measured accurately'));
 }

 if(monitor.accessibility){
  checks.push(item('accessibility','Accessibility service','ok','Connected; responds promptly when switching apps'));
 }else if(monitor.accessibilityEnabled){
  checks.push(item('accessibility','Accessibility service','unknown','Enabled in system settings; waiting for the service to connect'));
 }else if(tv){
  // #141：小米等电视的设置里根本没有无障碍入口，报「需要处理」家长也无从下手
  checks.push(item('accessibility','Accessibility service','unknown','Off. Many TVs have no accessibility settings entry; overlay + usage access can still track time. For automatic recovery after the system revokes it, see "Accessibility self-heal" below'));
 }else{
  checks.push(item('accessibility','Accessibility service','warn','Off. It is the most reliable way to be brought back to the foreground; enable it in system settings'));
 }

 // #222 / #219：电视无障碍自愈依赖 ADB 一次性授权的 WRITE_SECURE_SETTINGS；未授权或被固件拒写时家长要能看出来
 // 手机/平板可直接进系统设置开关无障碍，不展示面向电视包名的 ADB 命令
 if(tv&&!monitor.accessibility){
  const selfHeal=!!keepalive.writeSecureSettings;
  const denied=!!keepalive.writeSecureSettingsDenied;
  if(selfHeal&&denied){
   checks.push(item('guard','Accessibility self-heal','warn',
    'Permission granted, but this device\'s firmware still refuses secure-settings writes, so accessibility cannot be restored automatically. Use an external watchdog or re-enable it manually'));
  }else{
   checks.push(item('guard','Accessibility self-heal',selfHeal?'ok':'unknown',
    selfHeal
     ?'Granted: if the system revokes accessibility it is restored within seconds'
     :'Not granted: if the system revokes accessibility it cannot be restored automatically. Turn on "Network debugging" on the TV, then run adb shell pm grant com.tvxuetang.en.tv android.permission.WRITE_SECURE_SETTINGS'));
  }
 }

 if(monitor.notificationListener){
  checks.push(item('listener','Notification listener revival','ok',
   monitor.notificationListenerConnected?'Connected; if the system force-stops the app it will bring the guard service back':'Authorized; waiting for the system to connect'));
 }else{
  checks.push(item('listener','Notification listener revival','unknown',
   'Off (optional). After a force-stop the notification service can bring the app back without reading notification content; on TVs without an entry, enable it via ADB'));
 }

 if(keepalive.ignoringBattery){
  checks.push(item('battery','Battery optimization','ok','Battery optimization ignored; the system is less likely to kill it in the background'));
 }else if(tv){
  checks.push(item('battery','Battery optimization','unknown','TVs usually have no battery optimization option; if the system has one, set it to unrestricted'));
 }else if(monitor.service&&monitor.accessibility&&autostart.ok){
  // #233：MIUI 等系统把省电策略独立管理或在电池优化列表中隐藏第三方应用，isIgnoringBatteryOptimizations 仍返回 false；
  // 核心守护（服务、无障碍、开机自启）均正常时降级为「待确认」，避免持续红黄告警困扰家长。
  checks.push(item('battery','Battery optimization','unknown','The system does not report battery optimization as ignored, but the guard service, accessibility and auto-start are all healthy. On some Xiaomi/MIUI models, go to App info -> Battery saver and set it to No restrictions; ignore if that option is absent'));
 }else{
  checks.push(item('battery','Battery optimization','warn','Still limited by battery optimization; it may be killed after long periods of inactivity'));
 }

 if(!tv&&Number(keepalive.sdk)>=33){
  checks.push(item('notifications','Notifications',keepalive.notifications?'ok':'warn',
   keepalive.notifications?'Can show the persistent "Time management is running" notification':'Notifications are off; parents may not notice when the foreground service stops'));
 }

 if(!autostart.known){
  checks.push(item('autostart','Auto-start','unknown','This device does not report boot launches, so it cannot be judged automatically; enabling the accessibility service is recommended'));
 }else if(autostart.pending){
  checks.push(item('autostart','Auto-start','unknown','Just installed or updated; reboot once to see whether it takes effect'));
 }else if(autostart.ok){
  checks.push(item('autostart','Auto-start','ok',startedText(autostart)+(autostart.bootBroadcast?', boot broadcast received':'')));
 }else{
  checks.push(item('autostart','Auto-start','warn',`${startedText(autostart)}. The system may have blocked auto-start; allow it using the brand steps below.`));
 }

 return checks;
}

export function keepAliveSummary(device:any):KeepAliveSummary{
 if(!device)return{level:'unknown',text:'Reading device status',problems:0,pending:0};
 const checks=keepAliveChecks(device);
 const problems=checks.filter(c=>c.level==='warn').length;
 const pending=checks.filter(c=>c.level==='unknown').length;
 if(problems>0)return{level:'warn',text:`${problems} item(s) to fix`,problems,pending};
 if(pending>0)return{level:'unknown',text:`Mostly fine, ${pending} item(s) to confirm`,problems,pending};
 return{level:'ok',text:'All good',problems:0,pending:0};
}

export function brandTip(device:any):string{
 if(device?.keepalive?.brandTip)return device.keepalive.brandTip;
 return device?.flavor==='tv'
  ?'On the TV, go to Settings -> App management, find TVXueTang, allow auto-start, then allow background running. Menu names vary by brand.'
  :'On the phone, go to Settings -> App management, find TVXueTang, allow auto-start and background activity, and set the battery policy to Unrestricted.';
}

export function debugStatus(device:any):DebugStatus{
 const keepalive=device?.keepalive||{};
 return{usb:!!keepalive.usbDebugging,developer:!!keepalive.developerOptions};
}

export function debugText(device:any):string{
 const status=debugStatus(device);
 return `- Developer options: ${status.developer?'on':'off'}\n- USB debugging: ${status.usb?'on':'off'}`;
}