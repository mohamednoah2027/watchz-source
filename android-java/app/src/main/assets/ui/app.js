(function () {
  var I18N = {
    ar: {
      homeTitle: 'شاهدوا مع بعض',
      homeSub: 'موبايل واحد يشارك شاشته، والباقي يشاهدوا. من غير نت ومن غير راوتر.',
      homeHint: 'المرسل يشغّل الشبكة من موبايله، والباقي يدخل عليها من الكود.',
      lblSend: 'أنا المُرسِل', lblSendSub: 'أشارك شاشتي وأعمل كود',
      lblRecv: 'أنا المُستَقبِل', lblRecvSub: 'أمسح الكود وأشاهد',
      sendTitle: 'فيديو من الموبايل',
      shareTitle: 'مشاركة الشاشة',
      shareSub: 'المستقبل بيشوف بس. مفيش تحكم عنده، والفويس شات شغال بينكم.',
      shS1: 'دوس «اعمل الكود» وخلي أصحابك يمسحوا الكود.',
      shS2: 'لما يظهر مربع النظام اختار «تطبيق واحد» (A single app) وبعدين اختار التطبيق اللي هتشاركه. كده الإشعارات والمكالمات مش هتظهر عندهم.',
      shS3: 'لو اخترت «الشاشة بالكامل» كل حاجة هتظهر، حتى الإشعارات. شغّل عدم الإزعاج من الزرار اللي تحت عشان تقللها.',
      dndNo: 'عدم الإزعاج: دوس واسمح لـ watchz (مرة واحدة)',
      dndOff: 'عدم الإزعاج مقفول (دوس لتشغيله)',
      dndOn: 'عدم الإزعاج شغال (دوس لإيقافه)',
      shareGoLbl: 'اعمل الكود',
      fileModeLbl: 'أو شغّل فيديو من الموبايل بدل الشاشة',
      shareNow: '▶ ابدأ مشاركة الشاشة',
      shareWait: 'اختار التطبيق في مربع النظام…',
      shareLive: 'المشاركة شغالة. افتح التطبيق اللي عايز تشاركه.',
      shareCancel: 'المشاركة اتلغت. دوس «ابدأ مشاركة الشاشة» تاني.',
      shareFail: 'المشاركة ما بدأتش',
      testLbl: 'ابعت صورة اختبار (من غير التقاط الشاشة)',
      modeOne: 'ملف واحد', modeOneSub: 'الكل يشاهد نفس الفيديو',
      modeMany: 'بث عام', modeManySub: 'عدة ملفات وكل واحد يختار',
      pickPhone: 'من فيديوهات الموبايل', pickFiles: 'من الملفات',
      pickerTitle: 'فيديوهات الموبايل', pickerSub: 'دوس على الفيديو عشان تضيفه للبث',
      pickerDone: 'تم', pickerLoading: 'بندور على الفيديوهات…',
      pickerEmpty: 'مفيش فيديوهات ظاهرة.',
      goQr: 'اعمل الكود',
      qrTitle: 'الكود جاهز', qrSub: 'خلي أصحابك يمسحوا الكود من جوّه التطبيق',
      netLbl: 'الشبكة', passLbl: 'الباسورد', liveLbl: 'متصل',
      stopLbl: 'إيقاف البث',
      showLbl: '▶ ابدأ العرض',
      urlAddLbl: 'إضافة لينك', urlPlaceholder: 'الصق لينك فيديو (mp4)',
      eNoUrl: 'الصق اللينك الأول', eBadUrl: 'اللينك لازم يبدأ بـ http',
      recvTitle: 'امسح الكود', recvSub: 'الكود اللي على موبايل صاحبك',
      st1: 'افتح التطبيق عند صاحبك واختار «أنا المُرسِل»',
      st2: 'هو يعمل كود ويخليك تمسحه',
      st3: 'وافق على الشبكة اللي هتظهرلك، والبث يبدأ',
      listTitle: 'اختار الفيديو', listSub: 'المرسل باعت أكتر من فيديو',
      ovPrepare: 'بنجهّز الشبكة…', ovNet: 'بندخل على شبكة صاحبك…',
      ovConnect: 'بنوصل بالبث…', ovJoin: 'وافق على الشبكة في الرسالة اللي هتظهرلك',
      cancel: 'إلغاء',
      permTitle: 'صلاحيات التطبيق',
      permSub: 'التطبيق محتاج الأذونات دي عشان يشتغل صح. الموافقة مرة واحدة بس.',
      permMediaName: 'الفيديوهات', permMediaWhy: 'عشان تختار الفيديو اللي هتبثه',
      permCamName: 'الكاميرا', permCamWhy: 'عشان تمسح كود الدخول',
      permNearbyName: 'الأجهزة القريبة', permNearbyWhy: 'عشان التطبيق يعمل شبكة ويوصل عليها',
      permAllowAll: 'اسمح للكل', permSettings: 'إعدادات التطبيق', permSkip: 'كمّل من غير',
      permGranted: 'مسموح', permDenied: 'مرفوض', permPartial: 'جزئي', permUnknown: '—',
      permsLink: 'الصلاحيات',
      manualTitle: 'ادخل على الشبكة بإيدك',
      manualLocOff: 'الموقع (Location) مقفول، وده بيمنع الموبايل من الدخول على الشبكة تلقائي. شغّل الموقع وجرّب تاني، أو ادخل على الشبكة بإيدك:',
      manualLoc: 'افتح إعدادات الموقع',
      manualWifiOff: 'الواي فاي مقفول. شغّله الأول وبعدين دوس «جرّب تاني».',
      manualBody: 'التطبيق معرفش يدخل على شبكة صاحبك لوحده. افتح إعدادات الواي فاي وادخل على:',
      manualName: 'اسم الشبكة', manualPass: 'الباسورد',
      manualDone: 'دخلت، كمّل', manualRetry: 'جرّب تاني', manualWifi: 'افتح الواي فاي',
      lanOff: 'هوت سبوت تلقائي (دوس لو عايز نفس الواي فاي)',
      lanOn: 'نفس الواي فاي بدل الهوت سبوت (دوس للرجوع)',
      permFilesName: 'كل الملفات', permFilesWhy: 'عشان يشوف كل الفيديوهات على الموبايل', permFilesBtnLbl: 'افتح إعدادات كل الملفات',
      pickPermLbl: 'اسمح بالوصول للفيديوهات',
      openFilesLbl: 'افتح من الملفات',
      browsePhoneLbl: 'اتصفح الفون',
      sysPickerLbl: 'متصفح النظام',
      filesTitle: 'الملفات',
      pickLoading: 'بندور على الفيديوهات…',
      pickNoReply: 'التطبيق مجابش رد. جرّب «اتصفح الفون».',
      filesEmpty: 'مفيش فيديوهات في الفولدر ده',
      filesDenied: 'مش قادر أقرا الفولدر ده',
      pickWhyPerm: 'التطبيق مش مسموح له يقرا الفيديوهات. دوس الزرار تحت ووافق.',
      pickWhyPartial: 'مسموح لبعض الفيديوهات بس. من الإعدادات اختار «السماح بالكل».',
      pickWhyEmpty: 'مفيش فيديوهات على الموبايل.',
      pickWhyError: 'قراءة الفيديوهات فشلت.',
      eNoFile: 'اختار فيديو الأول',
      eHotspot: 'مش عارف أشغّل الشبكة من الموبايل ده. هتستخدم شبكة الواي فاي اللي إنتوا عليها دلوقتي.',
      eNet: 'معرفناش ندخل على الشبكة. جرّب تمسح الكود تاني، أو ادخل على الشبكة يدوي.',
      eConnect: 'مش لاقيين البث. اتأكد إن الموبايلين قريبين وإن البث شغال.',
      eBadQr: 'الكود ده مش بتاع watchz',
      ePlay: 'تعذر تشغيل الفيديو',
      eManual: 'موبايلك مش بيدعم الدخول التلقائي. ادخل يدوي على شبكة: ',
      ePick: 'حصلت مشكلة وإحنا بنفتح الفيديوهات',
      eTooMany: 'أقصى عدد 12 فيديو'
    },
    en: {
      homeTitle: 'Watch together',
      homeSub: 'One phone shares its screen, the rest just watch. No internet, no router.',
      homeHint: 'The sender starts its own network, everyone joins from the code.',
      lblSend: "I'm sending", lblSendSub: 'Share my screen, get a code',
      lblRecv: "I'm watching", lblRecvSub: 'Scan the code and play',
      sendTitle: 'Video from this phone',
      shareTitle: 'Share screen',
      shareSub: 'Receivers only watch. No control on their side, and voice chat works between you.',
      shS1: 'Tap "Make the code" and have your friends scan it.',
      shS2: 'When the system box appears choose "A single app", then pick the app to share. That keeps notifications and calls out of what they see.',
      shS3: 'If you choose "Entire screen" everything shows, notifications included. Turn on Do Not Disturb with the button below to cut them down.',
      dndNo: 'Do Not Disturb: tap and allow watchz (once)',
      dndOff: 'Do Not Disturb is off (tap to turn on)',
      dndOn: 'Do Not Disturb is on (tap to turn off)',
      shareGoLbl: 'Make the code',
      fileModeLbl: 'Or play a video file instead of the screen',
      shareNow: '▶ Start sharing the screen',
      shareWait: 'Pick the app in the system box…',
      shareLive: 'Sharing is live. Open the app you want to share.',
      shareCancel: 'Sharing was cancelled. Tap "Start sharing the screen" again.',
      shareFail: 'Sharing did not start',
      testLbl: 'Send a test picture (no screen capture)',
      modeOne: 'One file', modeOneSub: 'Everyone watches the same video',
      modeMany: 'Public broadcast', modeManySub: 'Several files, each picks one',
      pickPhone: 'From my phone', pickFiles: 'From files',
      pickerTitle: 'Videos on this phone', pickerSub: 'Tap a video to add it to the stream',
      pickerDone: 'Done', pickerLoading: 'Looking for videos…',
      pickerEmpty: 'No videos showing.',
      goQr: 'Make the code',
      qrTitle: 'Code is ready', qrSub: 'Have your friends scan it from inside the app',
      netLbl: 'Network', passLbl: 'Password', liveLbl: 'connected',
      stopLbl: 'Stop streaming',
      showLbl: '▶ Start the show',
      urlAddLbl: 'Add link', urlPlaceholder: 'Paste a video link (mp4)',
      eNoUrl: 'Paste the link first', eBadUrl: 'The link must start with http',
      recvTitle: 'Scan the code', recvSub: "The code on your friend's phone",
      st1: "Open watchz on your friend's phone, tap I'm sending",
      st2: 'They make a code and let you scan it',
      st3: 'Approve the network prompt and the stream starts',
      listTitle: 'Pick a video', listSub: 'The sender shared more than one',
      ovPrepare: 'Starting the network…', ovNet: 'Joining your friend\'s network…',
      ovConnect: 'Connecting to the stream…', ovJoin: 'Approve the network prompt on screen',
      cancel: 'Cancel',
      permTitle: 'App permissions',
      permSub: 'watchz needs these to work. You only answer once.',
      permMediaName: 'Videos', permMediaWhy: 'So you can pick the video to stream',
      permCamName: 'Camera', permCamWhy: 'So you can scan the join code',
      permNearbyName: 'Nearby devices', permNearbyWhy: 'So the app can start a network and join one',
      permAllowAll: 'Allow all', permSettings: 'App settings', permSkip: 'Skip for now',
      permGranted: 'Allowed', permDenied: 'Blocked', permPartial: 'Partial', permUnknown: '—',
      permsLink: 'Permissions',
      manualTitle: 'Join the network yourself',
      manualLocOff: 'Location is off, which can stop the phone from joining automatically. Turn it on and try again, or join the network yourself:',
      manualLoc: 'Open location settings',
      manualWifiOff: 'Wi-Fi is off. Turn it on, then tap "Try again".',
      manualBody: 'The app could not join your friend\'s network by itself. Open Wi-Fi settings and join:',
      manualName: 'Network', manualPass: 'Password',
      manualDone: 'I joined, continue', manualRetry: 'Try again', manualWifi: 'Open Wi-Fi',
      lanOff: 'Automatic hotspot (tap to use the same Wi-Fi instead)',
      lanOn: 'Same Wi-Fi instead of hotspot (tap to switch back)',
      permFilesName: 'All files', permFilesWhy: 'So it can see every video on the phone', permFilesBtnLbl: 'Open all-files settings',
      pickPermLbl: 'Allow access to videos',
      openFilesLbl: 'Open from files',
      browsePhoneLbl: 'Browse phone',
      sysPickerLbl: 'System picker',
      filesTitle: 'Files',
      pickLoading: 'Looking for videos…',
      pickNoReply: 'The app did not answer. Try "Browse phone".',
      filesEmpty: 'No videos in this folder',
      filesDenied: "Can't read this folder",
      pickWhyPerm: 'watchz is not allowed to read your videos. Tap the button below and allow it.',
      pickWhyPartial: 'Only some videos are allowed. In settings choose "Allow all".',
      pickWhyEmpty: 'No videos found on this phone.',
      pickWhyError: 'Reading videos failed.',
      eNoFile: 'Pick a video first',
      eHotspot: "This phone won't start its own network. Using the Wi-Fi you're both on.",
      eNet: 'Could not join the network. Scan again, or connect to it manually.',
      eConnect: 'Stream not found. Keep the phones close and check the stream is running.',
      eBadQr: 'That is not a watchz code',
      ePlay: "Couldn't play this video",
      eManual: 'Your phone cannot join automatically. Connect manually to: ',
      ePick: 'Something went wrong opening your videos',
      eTooMany: '12 videos is the maximum'
    }
  };

  var lang = 'ar';
  var mode = 'single';
  var files = [];
  var videos = [];
  var remote = null;
  var perms = { media: '?', camera: '?', nearby: '?', all: false };
  var statsTimer = null;
  var senderMode = 'single';
  var shareAsked = false;
  var screen = 'home';
  var ready = false;

  function $(s) { return document.querySelector(s); }
  function t(k) { return (I18N[lang] && I18N[lang][k]) || I18N.en[k] || k; }
  function txt(id, v) { var e = document.getElementById(id); if (e) e.textContent = v; }
  function el(id) { return document.getElementById(id); }

  function bridgeOk() {
    try { return !!(window.Wotchz && typeof Wotchz.init === 'function'); } catch (e) { return false; }
  }
  function showBanner() { var b = el('bridgeErr'); if (b) b.classList.add('on'); }
  function callB(name) {
    var args = Array.prototype.slice.call(arguments, 1);
    if (!bridgeOk()) { showBanner(); return false; }
    try { window.Wotchz[name].apply(window.Wotchz, args); return true; }
    catch (e) { toast(t('ePick') + ': ' + (e && e.message ? e.message : '')); return false; }
  }

  var toastTimer = null;
  function toast(msg) {
    var box = $('#toast');
    if (!box) return;
    box.textContent = msg;
    box.classList.add('on');
    clearTimeout(toastTimer);
    toastTimer = setTimeout(function () { box.classList.remove('on'); }, 4500);
  }
  function overlay(on, msg) {
    var o = $('#overlay');
    o.classList.toggle('on', !!on);
    if (msg) $('#ovText').textContent = msg;
  }
  function esc(s) {
    return String(s == null ? '' : s).replace(/[&<>"]/g, function (c) {
      return { '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;' }[c];
    });
  }

  var KEYMAP = { pickPhoneLbl: 'pickPhone', pickFilesLbl: 'pickFiles', goQrLbl: 'goQr',
                 showBtnLbl: 'showLbl',
                 pickerDoneLbl: 'pickerDone', ovCancel: 'cancel', permsLinkLbl: 'permsLink',
                 permAskLbl: 'permAllowAll', permSettingsLbl: 'permSettings', permSkipLbl: 'permSkip',
                 pickPermLbl: 'pickPermLbl', openFilesLbl: 'openFilesLbl',
                 browsePhoneLbl: 'browsePhoneLbl', sysPickerLbl: 'sysPickerLbl',
                 filesTitle: 'filesTitle', permFilesName: 'permFilesName',
                 permFilesWhy: 'permFilesWhy', permFilesBtnLbl: 'permFilesBtnLbl' };
  var IDS = ['testLbl','shareTitle','shareSub','shS1','shS2','shS3','shareGoLbl','fileModeLbl','homeTitle','homeSub','homeHint','lblSend','lblSendSub','lblRecv','lblRecvSub','sendTitle',
    'modeOne','modeOneSub','modeMany','modeManySub','pickPhoneLbl','pickFilesLbl','pickerTitle','pickerSub',
    'pickerDoneLbl','goQrLbl','qrTitle','qrSub','netLbl','passLbl','liveLbl','stopLbl','recvTitle','recvSub',
    'st1','st2','st3','listTitle','listSub','ovCancel','showBtnLbl','urlAddLbl','permTitle','permSub','permMediaName','permMediaWhy',
    'permCamName','permCamWhy','permNearbyName','permNearbyWhy','permAskLbl','permSettingsLbl','permSkipLbl',
    'permsLinkLbl','pickPermLbl','openFilesLbl','browsePhoneLbl','sysPickerLbl','filesTitle','permFilesName','permFilesWhy','permFilesBtnLbl'];

  function applyLang() {
    try { updateLanLbl(); } catch (e) {}
    document.documentElement.lang = lang;
    document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
    var b = $('#langBtn'); if (b) b.textContent = lang === 'ar' ? 'EN' : 'ع';
    IDS.forEach(function (id) { txt(id, t(KEYMAP[id] || id)); });
    if (senderMode === 'screen') txt('showBtnLbl', t('shareNow'));
    paintDnd();
    var ui = $('#urlInput');
    if (ui) ui.placeholder = t('urlPlaceholder');
    renderFiles();
    renderVideos();
    renderPerms();
    if (remote && remote.items) renderPickList();
  }

  function show(id) {
    screen = id;
    document.querySelectorAll('.screen').forEach(function (s) { s.classList.toggle('active', s.id === 's-' + id); });
    callB('setScreen', id);
    if (id === 'home') callB('leaveNetwork');
  }

  // ---------------------------------------------------------------- perms
  function permLabel(state) {
    if (state === 'granted') return t('permGranted');
    if (state === 'partial') return t('permPartial');
    if (state === 'denied') return t('permDenied');
    return t('permUnknown');
  }
  function permClass(state) {
    return state === 'granted' ? 'ok' : state === 'partial' ? 'half' : state === 'denied' ? 'no' : '';
  }
  function paintPerm(id, state) {
    var e = el(id);
    if (!e) return;
    e.textContent = permLabel(state);
    e.className = 'state ' + permClass(state);
  }
  function renderPerms() {
    paintPerm('permMediaState', perms.media);
    paintPerm('permCamState', perms.camera);
    paintPerm('permNearbyState', perms.nearby);
    paintPerm('permFilesState', perms.files);
  }
  function setPerms(p) {
    if (!p) return;
    perms = { media: p.media || '?', camera: p.camera || '?', nearby: p.nearby || '?', files: p.files || '?', all: !!p.all, sdk: p.sdk };
    if (!ready) return;
    renderPerms();
    if (screen === 'perm' && perms.all) show('home');
  }

  // ---------------------------------------------------------------- lists
  function renderFiles() {
    var box = $('#fileList');
    if (!box) return;
    box.innerHTML = '';
    files.forEach(function (f, i) {
      var d = document.createElement('div');
      d.className = 'file';
      d.innerHTML = '<span class="thumb">▶</span>' +
        '<span class="meta"><b>' + esc(f.name) + '</b><small dir="ltr">' + (f.mb || 0) + ' MB</small></span>' +
        '<button class="del" type="button">×</button>';
      d.querySelector('.del').addEventListener('click', function () { callB('removeVideo', i); });
      box.appendChild(d);
    });
    var cta = $('#goQr');
    if (cta) cta.disabled = files.length === 0;
  }

  function renderVideos() {
    var box = $('#videoList');
    if (!box) return;
    box.innerHTML = '';
    if (!videos.length) {
      if (!lastWhy) {
        var e = document.createElement('div');
        e.className = 'empty';
        e.textContent = t('pickerEmpty');
        box.appendChild(e);
      }
      return;
    }
    var chosen = {};
    files.forEach(function (f) {
      if (f.id !== undefined && f.id >= 0) chosen[String(f.id)] = true;
      if (f.path) chosen[f.path] = true;
    });
    videos.forEach(function (v) {
      var d = document.createElement('div');
      var isChosen = chosen[String(v.id)] || (v.path && chosen[v.path]);
      d.className = 'file' + (isChosen ? ' sel' : '');
      d.innerHTML = '<span class="thumb">▶</span>' +
        '<span class="meta"><b>' + esc(v.name) + '</b><small dir="ltr">' + (v.mb || 0) + ' MB</small></span>' +
        (isChosen ? '<span class="check">✓</span>' : '');
      d.addEventListener('click', function () {
        if (v.path) callB('addVideoPath', v.path);
        else callB('addVideo', String(v.id));
      });
      box.appendChild(d);
    });
  }

  // native may hand over a string or an already-parsed value: accept both
  function pj(v, fallback) {
    if (typeof v === 'string') { try { return JSON.parse(v); } catch (e) { jsLog('pj fail'); return fallback; } }
    return v == null ? fallback : v;
  }
  var jsEvents = [];
  function jsLog(s) { jsEvents.push(s); if (jsEvents.length > 40) jsEvents.shift(); }
  window.onerror = function (m, src, line) { jsLog('err ' + m + ' @' + line); };

  var lastWhy = '';
  var lastDiag = '';
  function showReason(why, diag) {
    var r = el('pickReason'), d = el('pickDiag'), btn = el('pickPermBtn');
    var msg = '';
    if (why === 'loading') msg = t('pickLoading');
    else if (why === 'perm') msg = t('pickWhyPerm');
    else if (why === 'partial') msg = t('pickWhyPartial');
    else if (why === 'empty') msg = t('pickWhyEmpty');
    else if (why === 'noreply') msg = t('pickNoReply');
    else if (why && why !== 'ok') msg = t('pickWhyError') + ' (' + why + ')';
    lastWhy = why && why !== 'ok' ? why : '';
    if (diag !== undefined && diag !== null) lastDiag = diag;
    if (r) r.textContent = msg;
    if (d) d.textContent = lastDiag
      ? lastDiag
      : (lastWhy ? 'sdk ' + (perms.sdk || '?') + ' · media ' + perms.media + ' · result ' + lastWhy : '');
    if (btn) btn.style.display = (why === 'perm' || why === 'partial') ? 'block' : 'none';
    var stuck = (why === 'empty' || why === 'perm' || why === 'partial' || why === 'noreply'
                 || (why && why !== 'ok' && why !== 'loading'));
    var fbtn = el('pickFilesBtn');
    if (fbtn) fbtn.style.display = stuck ? 'block' : 'none';
    var bbtn = el('browseBtn');
    if (bbtn) bbtn.style.display = stuck ? 'block' : 'none';
  }

  function startStats() {
    stopStats();
    statsTimer = setInterval(function () {
      if (!bridgeOk()) return;
      try {
        var st = JSON.parse(Wotchz.stats());
        txt('count', String((senderMode === 'screen' ? st.viewers : st.receivers) || 0));
        if (senderMode === 'screen' && screen === 'qr') txt('shareStatus', st.share === 'live' ? t('shareLive') : (shareAsked ? t('shareWait') : ''));
      } catch (e) {}
    }, 2000);
  }
  function stopStats() { if (statsTimer) clearInterval(statsTimer); statsTimer = null; }

  function parsePayload(text) {
    if (!text || text.indexOf('WOTCHZ1|') !== 0) return null;
    var p = text.split('|');
    if (p.length < 7) return null;
    return {
      mode: p[1] === 'multi' ? 'multi' : (p[1] === 'screen' ? 'screen' : 'single'),
      token: p[2], port: parseInt(p[3], 10) || 0, ips: p[4] || '',
      ssid: decodeURIComponent(p[5] || ''), pass: decodeURIComponent(p[6] || '')
    };
  }

  // ------------------------------------------------------------ native hooks
  window.wz = {
    onPerms: function (json) {
      var p = pj(json, null);
      if (!p) return;
      setPerms(p);
      paintDnd();
    },
    onPicked: function (json) {
      var list = pj(json, []);
      files = list || [];
      renderFiles(); renderVideos();
      if (screen === 'picker' && mode === 'single' && files.length) show('send');
    },
    onVideos: function (json, why, diag) {
      stopPickWatch();
      var list = pj(json, []);
      videos = list || [];
      showReason(why || (videos.length ? 'ok' : 'empty'), diag);
      renderVideos();
    },
    onBrowse: function (json) {
      renderBrowse(pj(json, null));
    },
    browseUp: function () { goUp(); },
    onPickError: function (reason) {
      overlay(false);
      if (reason === 'badurl') { toast(t('eBadUrl')); return; }
      toast(t('ePick') + (reason ? ' (' + reason + ')' : ''));
    },
    onPickCancel: function () { overlay(false); },
    onNeedPerm: function () { showReason('perm'); },
    onTooMany: function () { toast(t('eTooMany')); },
    onFiles: function (json) { window.wz.onPicked(json); },
    onSenderReady: function (o) {
      overlay(false);
      if (o.net === 'lan' && !lanOnly) toast(t('eHotspot'));
      $('#qrImg').src = o.qr;
      txt('netSsid', o.ssid ? o.ssid : '—');
      txt('netPass', o.pass ? o.pass : '—');
      txt('count', '0');
      senderMode = o.mode;
      var sb = $('#showBtn');
      if (sb) sb.style.display = (o.mode === 'single' || o.mode === 'screen') ? 'block' : 'none';
      txt('showBtnLbl', o.mode === 'screen' ? t('shareNow') : t('showLbl'));
      txt('shareStatus', '');
      paintDnd();
      show('qr');
      startStats();
    },
    onTestState: function (s) { txt('shareStatus', 'test: ' + s); },
    onShareStarted: function () { shareAsked = true; txt('shareStatus', t('shareLive')); },
    onShareError: function (why) {
      shareAsked = false;
      txt('shareStatus', why === 'cancel' ? t('shareCancel') : t('shareFail') + ' (' + why + ')');
      toast(why === 'cancel' ? t('shareCancel') : t('shareFail') + ' (' + why + ')');
    },
    onSenderFailed: function (why) { overlay(false); toast(why && why !== 'nofile' ? 'error: ' + why : t('eNoFile')); },
    onNet: function (ok, reason) {
      jsLog('onNet ' + ok + ' ' + (reason || ''));
      if (!ok) { overlay(false); showManual(reason); return; }
      overlay(true, t('ovConnect'));
      connectRemote();
    },
    onManifest: function (json, ip) {
      overlay(false);
      if (!remote) { toast(t('eConnect')); show('recv'); return; }
      var m; try { m = JSON.parse(json); } catch (e) { toast(t('eConnect')); show('recv'); return; }
      remote.host = ip;
      if (m.kind === 'screen' && m.screen) {
        remote.voice = m.voice || 0;
        if (!callB('watchScreen', ip, String(m.screen), String(m.voice || 0), remote.token)) toast(t('ePlay'));
        return;
      }
      remote.base = 'http://' + ip + ':' + remote.port + '/api/v?t=' + remote.token;
      remote.items = m.items || [];
      if (!remote.items.length) { toast(t('eConnect')); show('recv'); return; }
      remote.voice = m.voice || 0;
      if (m.mode === 'single') watchHost();
      else if (remote.items.length === 1) play(0);
      else { renderPickList(); show('list'); }
    },
    onConnectFailed: function (why) { jsLog('connect failed ' + (why || '')); overlay(false); toast(t('eConnect')); show('recv'); },
    onScan: function (text) {
      if (!text) return;
      var r = parsePayload(text);
      if (!r) { toast(t('eBadQr')); return; }
      remote = r;
      if (r.ssid) {
        overlay(true, t('ovJoin'));
        setTimeout(function () { overlay(true, t('ovNet')); }, 900);
        if (!callB('joinNetwork', r.ssid, r.pass)) overlay(false);
      } else {
        overlay(true, t('ovConnect'));
        connectRemote();
      }
    },
    closeTop: function () {
      var d = document.getElementById('diagPanel');
      if (d && d.style.display === 'flex') { d.style.display = 'none'; return true; }
      var m = document.getElementById('manualPanel');
      if (m && m.style.display === 'flex') { hideManual(); callB('leaveNetwork'); show('home'); return true; }
      var o = document.getElementById('overlay');
      if (o && o.classList.contains('on')) { overlay(false); callB('leaveNetwork'); show('home'); return true; }
      return false;
    },
    goHome: function () {
      stopStats();
      callB('senderStop');
      overlay(false);
      show('home');
    },
    showScreen: function (id) {
      if (id === 'home') {
        stopStats();
        callB('senderStop');
        overlay(false);
        show('home');
      } else {
        show(id);
      }
    }
  };

  function connectRemote() {
    if (!remote) { overlay(false); return; }
    if (!callB('connect', remote.ips, remote.port, remote.token)) overlay(false);
  }

  function renderPickList() {
    var box = $('#pickList');
    if (!box || !remote || !remote.items) return;
    box.innerHTML = '';
    remote.items.forEach(function (it, i) {
      var d = document.createElement('div');
      d.className = 'file';
      d.innerHTML = '<span class="thumb">▶</span>' +
        '<span class="meta"><b>' + esc(it.name) + '</b><small dir="ltr">' + Math.round((it.size || 0) / 1048576) + ' MB</small></span>' +
        '<button class="go" type="button">▶</button>';
      d.addEventListener('click', function () { play(i); });
      box.appendChild(d);
    });
  }

  function watchHost() {
    if (!remote || !remote.host) return;
    var base = 'http://' + remote.host + ':' + remote.port + '/api/v?t=' + remote.token;
    var state = 'http://' + remote.host + ':' + remote.port + '/api/state?t=' + remote.token;
    if (!callB('watchFull', base, state, remote.host, String(remote.voice || 0), remote.token)) toast(t('ePlay'));
  }

  function play(i) {
    var it = remote.items[i];
    if (!it) return;
    if (!callB('play', remote.base + '&i=' + i, it.name || '')) toast(t('ePlay'));
  }

  // ------------------------------------------------------------ file browser
  var curDir = '';

  function openBrowser(path) {
    show('files');
    var box = $('#filesList');
    if (box) box.innerHTML = '<div class="empty">' + t('pickerLoading') + '</div>';
    var res = '';
    try { res = Wotchz.browse(path || ''); } catch (e) { res = ''; }
    var o = null;
    try { o = JSON.parse(res); } catch (e) { o = null; }
    renderBrowse(o);
  }

  function goUp() {
    if (!curDir) { show('picker'); return; }
    var res = '';
    try { res = Wotchz.browse(curDir); } catch (e) { res = ''; }
    var o = null;
    try { o = JSON.parse(res); } catch (e) { o = null; }
    if (o && o.parent && o.parent !== curDir) openBrowser(o.parent);
    else show('picker');
  }

  function renderBrowse(o) {
    var box = $('#filesList'), diag = $('#filesDiag'), pathEl = $('#filesPath');
    if (!box) return;
    box.innerHTML = '';
    if (!o) {
      if (diag) diag.textContent = 'browse: no answer';
      if (pathEl) pathEl.textContent = '';
      return;
    }
    curDir = o.path || '';
    if (pathEl) pathEl.textContent = curDir;
    if (diag) {
      diag.textContent = o.error
        ? 'browse: ' + o.error + ' · ' + ((o.dirs || []).length) + ' dirs · ' + ((o.files || []).length) + ' files'
        : ((o.dirs || []).length) + ' dirs · ' + ((o.files || []).length) + ' files';
    }
    if (o.error) {
      var e1 = document.createElement('div');
      e1.className = 'empty';
      e1.textContent = t('filesDenied');
      box.appendChild(e1);
      return;
    }
    (o.dirs || []).forEach(function (d) {
      var row = document.createElement('div');
      row.className = 'file';
      row.innerHTML = '<span class="thumb">📁</span><span class="meta"><b>' + esc(d.name) + '</b></span>';
      row.addEventListener('click', function () { openBrowser(d.path); });
      box.appendChild(row);
    });
    (o.files || []).forEach(function (f) {
      var row = document.createElement('div');
      row.className = 'file';
      row.innerHTML = '<span class="thumb">▶</span><span class="meta"><b>' + esc(f.name) + '</b>' +
        '<small dir="ltr">' + (f.mb || 0) + ' MB</small></span>';
      row.addEventListener('click', function () {
        callB('addVideoPath', f.path);
        show('send');
      });
      box.appendChild(row);
    });
    if (!(o.dirs || []).length && !(o.files || []).length) {
      var e2 = document.createElement('div');
      e2.className = 'empty';
      e2.textContent = t('filesEmpty');
      box.appendChild(e2);
    }
  }

  // ------------------------------------------------------------ manual join + same-Wi-Fi mode
  var lanOnly = false;
  function updateLanLbl() {
    var e = $('#lanLbl');
    if (e) e.textContent = t(lanOnly ? 'lanOn' : 'lanOff');
    var b = $('#lanToggle');
    if (b) b.classList.toggle('on', lanOnly);
  }
  function showManual(reason) {
    var wifiOff = reason === 'wifioff', locOff = reason === 'locoff';
    var p = $('#manualPanel'); if (!p) return;
    $('#manualTitle').textContent = t('manualTitle');
    $('#manualBody').textContent = wifiOff ? t('manualWifiOff') : (locOff ? t('manualLocOff') : t('manualBody'));
    txt('manualLocLbl', t('manualLoc'));
    $('#manualLoc').style.display = locOff ? 'block' : 'none';
    var creds = $('#manualCreds');
    creds.style.display = wifiOff ? 'none' : 'block';
    creds.innerHTML = '<div><small>' + esc(t('manualName')) + '</small><b dir="ltr">' + esc(remote && remote.ssid || '') + '</b></div>' +
      '<div><small>' + esc(t('manualPass')) + '</small><b dir="ltr">' + esc(remote && remote.pass || '') + '</b></div>';
    txt('manualDoneLbl', t('manualDone'));
    txt('manualRetryLbl', t('manualRetry'));
    txt('manualWifiLbl', t('manualWifi'));
    $('#manualDone').style.display = wifiOff ? 'none' : 'block';
    p.style.display = 'flex';
  }
  function hideManual() { var p = $('#manualPanel'); if (p) p.style.display = 'none'; }

  // ------------------------------------------------------------ hidden diagnostics (tap the logo 5 times)
  var logoTaps = 0, logoTimer = null;
  var brandEl = document.querySelector('.brand');
  if (brandEl) brandEl.addEventListener('click', function () {
    logoTaps++;
    clearTimeout(logoTimer);
    logoTimer = setTimeout(function () { logoTaps = 0; }, 2500);
    if (logoTaps >= 5) { logoTaps = 0; openDiag(); }
  });
  function openDiag() {
    var txt = '';
    try { txt = Wotchz.diag(); } catch (e) { txt = 'diag unavailable: ' + e; }
    txt += '--- js\nscreen ' + screen + ' · lang ' + lang + ' · videos ' + videos.length + ' · files ' + files.length + '\n' + jsEvents.join('\n');
    var p = document.getElementById('diagText'); if (p) p.textContent = txt;
    var d = document.getElementById('diagPanel'); if (d) d.style.display = 'flex';
  }
  var dd = document.getElementById('diagDump');
  if (dd) dd.addEventListener('click', function () { try { Wotchz.dumpFrame(); } catch (e) {} document.getElementById('diagPanel').style.display = 'none'; });
  var dc = document.getElementById('diagClose');
  if (dc) dc.addEventListener('click', function () { document.getElementById('diagPanel').style.display = 'none'; });

  function paintDnd() {
    var st = 'noaccess';
    try { st = Wotchz.dndState(); } catch (e) {}
    var k = st === 'on' ? 'dndOn' : (st === 'off' ? 'dndOff' : 'dndNo');
    txt('dndLbl', t(k)); txt('dndLbl2', t(k));
  }
  function toggleDnd() { try { Wotchz.dndToggle(); } catch (e) {} setTimeout(paintDnd, 300); }

  // ------------------------------------------------------------ wiring
  (function () {
    var b = $('#lanToggle');
    if (b) b.addEventListener('click', function () { lanOnly = !lanOnly; callB('setLan', lanOnly); updateLanLbl(); });
    var d = $('#manualDone');
    if (d) d.addEventListener('click', function () { hideManual(); overlay(true, t('ovConnect')); connectRemote(); });
    var r = $('#manualRetry');
    if (r) r.addEventListener('click', function () {
      hideManual();
      if (remote && remote.ssid) { overlay(true, t('ovNet')); if (!callB('joinNetwork', remote.ssid, remote.pass)) overlay(false); }
    });
    var lc = $('#manualLoc');
    if (lc) lc.addEventListener('click', function () { callB('openLocationSettings'); });
    var w = $('#manualWifi');
    if (w) w.addEventListener('click', function () { callB('openWifiPanel'); });
    var c = $('#manualCancel');
    if (c) c.addEventListener('click', function () { hideManual(); callB('leaveNetwork'); show('home'); });
  })();
  document.querySelectorAll('[data-go]').forEach(function (b) {
    b.addEventListener('click', function () {
      var go = b.getAttribute('data-go');
      if (go === 'share') { show('share'); paintDnd(); }
      else if (go === 'backsend') { show('send'); }
      else if (go === 'backfiles') { goUp(); }
      else if (go === 'recv') { show('recv'); }
      else if (go === 'home') { stopStats(); callB('senderStop'); show('home'); }
    });
  });

  $('#langBtn').addEventListener('click', function () {
    lang = lang === 'ar' ? 'en' : 'ar';
    callB('setLang', lang);
    applyLang();
  });

  document.querySelectorAll('.seg-btn').forEach(function (b) {
    b.addEventListener('click', function () {
      document.querySelectorAll('.seg-btn').forEach(function (x) { x.classList.remove('active'); });
      b.classList.add('active');
      mode = b.getAttribute('data-mode');
      callB('setMode', mode);
      renderFiles();
    });
  });

  var pickWatch = null;
  function stopPickWatch() { if (pickWatch) { clearTimeout(pickWatch); pickWatch = null; } }

  $('#pickPhone').addEventListener('click', function () {
    videos = [];
    var box = $('#videoList');
    if (box) box.innerHTML = '';
    showReason('loading', 'sdk ' + (perms.sdk || '?') + ' · media ' + perms.media + ' · files ' + perms.files + ' · waiting');
    show('picker');
    if (!callB('listVideos')) { showReason('noreply'); return; }
    stopPickWatch();
    pickWatch = setTimeout(function () {
      pickWatch = null;
      showReason('noreply', 'sdk ' + (perms.sdk || '?') + ' · media ' + perms.media + ' · no reply');
      renderVideos();
    }, 6000);
  });

  $('#pickFiles').addEventListener('click', function () { callB('pickVideos', mode === 'single' ? 1 : 12); });

  var urlBtn = $('#urlAdd');
  if (urlBtn) urlBtn.addEventListener('click', function () {
    var box = $('#urlInput');
    var v = box ? String(box.value || '').trim() : '';
    if (!v) { toast(t('eNoUrl')); return; }
    if (v.indexOf('http') !== 0) { toast(t('eBadUrl')); return; }
    if (callB('addVideoUrl', v) && box) box.value = '';
  });

  $('#pickerDone').addEventListener('click', function () { show('send'); });

  $('#pickPermBtn').addEventListener('click', function () { callB('requestAll'); });
  $('#pickFilesBtn').addEventListener('click', function () { callB('pickVideos', mode === 'single' ? 1 : 12); });
  $('#browseBtn').addEventListener('click', function () { openBrowser(''); });
  $('#filesSysBtn').addEventListener('click', function () { callB('pickVideos', mode === 'single' ? 1 : 12); });

  $('#permAsk').addEventListener('click', function () { callB('requestAll'); });
  $('#permFilesBtn').addEventListener('click', function () { callB('openAllFiles'); });
  $('#permSettings').addEventListener('click', function () { callB('openSettings'); });
  $('#permSkip').addEventListener('click', function () { show('home'); });
  $('#openPerm').addEventListener('click', function () { show('perm'); });

  $('#goQr').addEventListener('click', function () {
    if (!files.length) { toast(t('eNoFile')); return; }
    overlay(true, t('ovPrepare'));
    senderMode = 'single';
    if (!callB('senderStart', 'single')) overlay(false);
  });

  var showBtn = $('#showBtn');
  if (showBtn) showBtn.addEventListener('click', function () {
    if (senderMode === 'screen') { shareAsked = true; callB('startShare'); } else callB('startShow');
  });
  var shareGo = $('#shareGo');
  if (shareGo) shareGo.addEventListener('click', function () {
    shareAsked = false; senderMode = 'screen';
    overlay(true, t('ovPrepare'));
    if (!callB('senderStart', 'screen')) overlay(false);
  });
  var fmb = $('#fileModeBtn');
  if (fmb) fmb.addEventListener('click', function () { senderMode = 'single'; callB('clearVideos'); files = []; renderFiles(); show('send'); });
  var tb = $('#testBtn'); if (tb) tb.addEventListener('click', function () { callB('startTest'); });
  var d1 = $('#dndBtn'); if (d1) d1.addEventListener('click', toggleDnd);
  var d2 = $('#dndBtn2'); if (d2) d2.addEventListener('click', toggleDnd);

  $('#stopBtn').addEventListener('click', function () { stopStats(); callB('senderStop'); show('home'); });
  $('#scanBtn').addEventListener('click', function () { callB('scan'); });
  $('#ovCancel').addEventListener('click', function () { overlay(false); callB('leaveNetwork'); show('home'); });

  // boot
  var info = null;
  if (bridgeOk()) {
    try { info = JSON.parse(Wotchz.init()); } catch (e) { showBanner(); }
  } else {
    showBanner();
  }
  if (info && info.lang) lang = info.lang;
  if (info && info.perms) perms = { media: info.perms.media, camera: info.perms.camera,
                                     nearby: info.perms.nearby, files: info.perms.files, all: !!info.perms.all, sdk: info.perms.sdk };
  applyLang();
  ready = true;
  if (perms.all) {
    show('home');
  } else {
    show('perm');
    if (info && info.firstRun) setTimeout(function () { callB('requestAll'); }, 400);
  }
})();
