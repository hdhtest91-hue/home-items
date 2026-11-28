// 우리집 물품관리 - Google 시트 + Apps Script 서버
//
// 시트 구성 (setup() 실행 시 자동 생성)
//   물품          : 현재 보관 중인 물품 목록
//   기록          : 입고/출고/수정/삭제 이력
//   설정          : 가족 비밀번호, 카카오 앱 키, 알림 기준 일수
//   카톡 받는 사람 : 보내는 계정의 카톡 친구 중 앱에 등록한 사람. '받기'를 체크한 사람에게만 알림이 가요.
//
// 알림: 매일 아침 8시, 가족 중 한 명의 카카오 계정(보내는 계정)이
//       '친구에게 보내기'로 체크된 사람들에게 카톡을 보내요. 보내는 사람 본인은 알림을 받지 않아요.

const SHEET_ITEMS = '물품';
const SHEET_LOGS = '기록';
const SHEET_SETTINGS = '설정';
const SHEET_RECIP = '카톡 받는 사람';
const TZ = 'Asia/Seoul';
const ITEM_COLS = ['id', 'name', 'category', 'qty', 'unit', 'expiry', 'memo', 'createdAt', 'updatedAt', 'image', 'spot', 'purpose'];
// 집 지도의 수납 위치 배치. 앱의 '✎ 위치 편집'에서 바꾸면 스크립트 속성(LAYOUT_JSON)에 저장돼요.
// 방 모양은 Index.html의 HOUSE에 있고, 여기에는 방마다 수납 위치 목록만 저장해요.
const MAX_SPOTS_PER_ROOM = 20;
const MAX_LAYOUT_CHARS = 8500; // 스크립트 속성 한 칸 한도(9KB) 안으로
const LOG_COLS = ['at', 'type', 'itemName', 'qty', 'unit', 'note', 'by'];
const RECIP_COLS = ['받기', '이름', 'uuid', '마지막 확인', '카카오 회원번호'];
// 보관 분류 기본값. 앱의 '✎ 분류 편집'에서 추가/이름 변경/순서 변경/삭제하면 스크립트 속성에 저장돼요.
// 추천 분류로 정리: 지금 분류를 모두 지우고 DEFAULT_CATS로 바꿔요.
// 물품은 같은 id면 그대로, 새 목록에 있는 이름의 분류(예: 직접 만든 "영양제")면 새 분류로, 그 밖의 분류는 "기타"로 옮겨요.
const CAT_PRESET = 'v2'; // 새 기본 분류 목록의 버전. 앱을 처음 열 때 한 번만 자동으로 정리해요
function applyCatPreset_(by) {
  const next = DEFAULT_CATS.map(c => ({ id: c.id, label: c.label, hint: c.hint }));
  const keep = {}, byLabel = {};
  const nl = s => String(s || '').replace(/\s+/g, '').toLowerCase();
  next.forEach(c => { keep[c.id] = true; byLabel[nl(c.label)] = c.id; });
  const labelOf = {}; cats_().forEach(c => { labelOf[c.id] = c.label; });
  const sh = sheet_(SHEET_ITEMS);
  const n = sh.getLastRow() - 1;
  let moved = 0, toEtc = 0;
  if (n > 0) {
    const col = sh.getRange(2, 3, n, 1).getValues();
    col.forEach(r => {
      const id = String(r[0]);
      if (keep[id]) return;
      const to = byLabel[nl(labelOf[id])] || FALLBACK_CAT;
      r[0] = to; moved++; if (to === FALLBACK_CAT) toEtc++;
    });
    if (moved) sh.getRange(2, 3, n, 1).setValues(col);
  }
  props_().setProperty('CATS_JSON', JSON.stringify(next));
  props_().setProperty('CATS_PRESET', CAT_PRESET);
  writeLog_('edit', '보관 분류를 추천 목록으로 정리', moved, '', moved ? '물품 ' + moved + '개 이동 (기타로 ' + toEtc + '개)' : '', by || '');
}
function ensureCatPreset_() {
  if (props_().getProperty('CATS_PRESET') === CAT_PRESET) return;
  applyCatPreset_('');
}

const DEFAULT_CATS = [
  { id: 'fridge', label: '냉장', hint: '0~5°C' },
  { id: 'freezer', label: '냉동', hint: '-18°C 이하' },
  { id: 'pantry', label: '실온', hint: '상온 보관' },
  { id: 'medicine', label: '의약품 건강', hint: '' },
  { id: 'supplement', label: '영양제', hint: '' },
  { id: 'kitchenware', label: '주방용품', hint: '' },
  { id: 'living', label: '생활용품', hint: '' },
  { id: 'cleaning', label: '청소 관리', hint: '' },
  { id: 'docs', label: '문서책', hint: '' },
  { id: 'etc', label: '기타', hint: '' },
];
const FALLBACK_CAT = 'etc'; // 지울 수 없는 분류. 지운 분류의 물품이 여기로 옮겨져요
const MAX_CATS = 20;
const MAX_LOG_ROWS = 2000;
const SETTING_ROWS = [
  ['가족 비밀번호', '1782', '앱을 처음 열 때 입력하는 암호예요. 꼭 바꿔 주세요. 비워 두면 암호 없이 열려요.'],
  ['카카오 REST API 키', '', 'Kakao Developers > 내 애플리케이션 > 앱 키 > REST API 키'],
  ['카카오 Client Secret', '', '카카오 로그인 > 보안 > Client Secret을 "사용함"으로 켰을 때만 입력'],
  ['알림 기준 일수', 3, '유통기한이 며칠 남았을 때부터 알릴지'],
  ['식품안전나라 인증키', '', '한국 가공식품 이름 검색(선택). foodsafetykorea.go.kr > 데이터활용서비스(OpenAPI) > 인증키 신청'],
  ['제미나이 API 키', '', '사진으로 유통기한을 읽을 때 쓰는 Google Gemini API 키(선택). aistudio.google.com/apikey 에서 만들고, 앱의 더보기 > 사진 인식에서 넣어도 돼요'],
];
const KAKAO_SCOPE = 'friends,talk_message';

// ---------------------------------------------------------------- 웹앱 진입점

function doGet(e) {
  const p = (e && e.parameter) || {};
  if (p.code || p.error) return kakaoCallback_(p);
  if (p.kakao === 'join' || p.kakao === 'sender') return kakaoStartPage_(p.kakao);
  return HtmlService.createHtmlOutputFromFile('Index')
    .setTitle('우리집 물품관리')
    .addMetaTag('viewport', 'width=device-width, initial-scale=1, viewport-fit=cover');
}

// 화면(Index.html)이 google.script.run.api(...)로 호출하는 단일 진입점
// 안드로이드 앱이 일반 인터넷 요청(POST)으로 부르는 입구예요. 구글 시트와 데이터는 그대로 쓰고, 부르는 방법만 늘렸어요.
// 요청: {action, pin, payload} → 응답: {ok:true, result} 또는 {ok:false, error}
function doPost(e) {
  let out;
  try {
    const b = JSON.parse((e && e.postData && e.postData.contents) || '{}');
    out = { ok: true, result: api(String(b.action || ''), b.pin, b.payload === undefined ? null : b.payload) };
  } catch (err) {
    out = { ok: false, error: String((err && err.message) || err) };
  }
  return ContentService.createTextOutput(JSON.stringify(out)).setMimeType(ContentService.MimeType.JSON);
}

function api(action, pin, payload) {
  checkPin_(pin);
  switch (action) {
    case 'check': return { ok: true };
    case 'load': return load_();
    case 'add': return withLock_(() => addItem_(payload));
    case 'update': return withLock_(() => updateItem_(payload));
    case 'move': return withLock_(() => moveItem_(payload));
    case 'delete': return withLock_(() => deleteItem_(payload));
    case 'notifyItem': return notifyItem_(payload);
    case 'cat': return withLock_(() => catOp_(payload));
    case 'spots': return spotOp_(payload);
    case 'bulkAdd': return withLock_(() => bulkAdd_(payload));
    case 'productSearch': return productSearch_(payload);
    case 'photoSearch': return photoSearch_(payload);
    case 'productImage': return productImage_(payload);
    case 'scanLabel': return scanLabel_(payload);
    // 앱의 ⚙️ 설정 화면 (구글 시트를 열지 않고 설정할 수 있게)
    case 'settings': return settingsView_();
    case 'saveSettings': saveSettings_(payload); return settingsView_();
    case 'setRecipient': setRecipient_(payload); return settingsView_();
    case 'refreshFriends': syncFriends_(senderAccess_()); return settingsView_();
    case 'kakaoStart': return kakaoStart_();
    case 'kakaoResult': return kakaoResult_(payload);
    case 'testKakao': {
      const r = sendToRecipients_(TEST_TEXT);
      return Object.assign(settingsView_(), { sent: r });
    }
    default: throw new Error('알 수 없는 요청이에요: ' + action);
  }
}

// ---------------------------------------------------------------- 앱 안의 설정 화면

const DEFAULT_PIN = 'change-me';
const TEST_TEXT = '✅ 우리집 물품관리 카톡 알림 테스트예요. 매일 아침 8시에 유통기한이 임박한 물품을 알려드릴게요.';

function settingsView_() {
  const s = settings_();
  const p = props_();
  return {
    pinIsDefault: s.pin === DEFAULT_PIN,
    keyMasked: s.key ? s.key.slice(0, 4) + '••••' + s.key.slice(-4) : '',
    hasSecret: !!s.secret,
    foodKeyMasked: s.foodKey ? s.foodKey.slice(0, 3) + '••••' + s.foodKey.slice(-3) : '',
    geminiKeyMasked: (s.geminiKey || p.getProperty('GEMINI_KEY')) ? '있음' : '',
    days: s.days,
    redirect: appUrl_(),
    connected: !!p.getProperty('KAKAO_REFRESH'),
    status: p.getProperty('KAKAO_STATUS') || '',
    recipients: recipientsView_(),
    live: liveInfo_(),
  };
}

// 카카오가 마지막으로 알려준 친구 목록과 비교해서, 지금 보낼 수 있는 사람인지 표시해요 (모르면 null)
function liveInfo_() {
  try { const v = JSON.parse(props_().getProperty('KAKAO_LIVE') || 'null'); return v ? { count: v.uuids.length, at: v.at } : null; }
  catch (e) { return null; }
}
const SELF_ID = '__self__';
function selfOn_() { return props_().getProperty('KAKAO_SELF') === '1'; }
function recipientsView_() {
  let set = null;
  try { const v = JSON.parse(props_().getProperty('KAKAO_LIVE') || 'null'); if (v) set = v.uuids; } catch (e) {}
  const list = readRecipients_().map(r => Object.assign(r, { live: set ? set.indexOf(r.uuid) >= 0 : null }));
  // 보내는 계정 본인은 카카오 친구 목록에 나오지 않아서, '나에게 보내기'로 받을 수 있게 맨 위에 따로 보여줘요
  if (props_().getProperty('KAKAO_REFRESH')) list.unshift({ on: selfOn_(), name: '나 (보내는 계정)', uuid: SELF_ID, kid: '', live: true });
  return list;
}

function setSetting_(label, value) {
  const sh = sheet_(SHEET_SETTINGS);
  if (!sh) throw new Error('설정 시트가 없어요. Apps Script에서 setup()을 먼저 실행해 주세요.');
  let row = sh.getDataRange().getValues().findIndex(r => String(r[0]).trim() === label);
  if (row < 0) {
    const def = SETTING_ROWS.find(r => r[0] === label);
    sh.appendRow([label, '', def ? def[2] : '']);
    row = sh.getLastRow() - 1;
  }
  const cell = sh.getRange(row + 1, 2);
  if (label !== '알림 기준 일수') cell.setNumberFormat('@');
  cell.setValue(value);
}

function saveSettings_(p) {
  p = p || {};
  if (p.pin != null) {
    const pin = String(p.pin).trim();
    if (pin.length < 4) throw new Error('가족 비밀번호는 4글자 이상으로 정해 주세요.');
    if (pin === DEFAULT_PIN) throw new Error('처음 비밀번호(change-me)와 다른 값으로 정해 주세요.');
    setSetting_('가족 비밀번호', pin);
  }
  if (p.key) {
    const key = String(p.key).trim();
    if (!/^[0-9a-f]{20,64}$/i.test(key)) throw new Error('카카오 REST API 키 형식이 아니에요. 앱 키 화면의 "REST API 키"를 그대로 복사해 주세요.');
    setSetting_('카카오 REST API 키', key);
  }
  if (p.clearSecret) setSetting_('카카오 Client Secret', '');
  else if (p.secret) setSetting_('카카오 Client Secret', String(p.secret).trim());
  if (p.clearFood) setSetting_('식품안전나라 인증키', '');
  else if (p.foodKey) {
    const fk = String(p.foodKey).trim();
    if (!/^[A-Za-z0-9]{16,64}$/.test(fk)) throw new Error('식품안전나라 인증키 형식이 아니에요. 인증키 화면에서 키를 그대로 복사해 주세요.');
    setSetting_('식품안전나라 인증키', fk);
  }
  if (p.clearGemini) setSetting_('제미나이 API 키', '');
  else if (p.geminiKey) {
    const gk = String(p.geminiKey).trim().replace(/^["']|["']$/g, '');
    // 키는 AIza…, AQ… 처럼 시작이 달라질 수 있어서 시작 글자는 보지 않고, 영문·숫자·. _ - 로 된 긴 글자인지만 확인해요
    if (!/^[0-9A-Za-z._~+\/=-]{20,300}$/.test(gk)) throw new Error('Gemini API 키 모양이 아니에요. 키를 앞뒤 빈칸 없이 그대로 복사해 붙여넣어 주세요. (영문·숫자로 된 20글자 이상의 긴 글이에요)');
    setSetting_('제미나이 API 키', gk);
  }
  if (p.days != null) {
    const d = Math.floor(Number(p.days));
    if (!(d >= 0 && d <= 60)) throw new Error('알림 기준 일수는 0~60 사이로 정해 주세요.');
    setSetting_('알림 기준 일수', d);
  }
}

function setRecipient_(p) {
  if (p && String(p.uuid) === SELF_ID) { props_().setProperty('KAKAO_SELF', p.on ? '1' : '0'); return; }
  const sh = sheet_(SHEET_RECIP);
  const n = sh.getLastRow() - 1;
  if (n < 1) throw new Error('받는 사람 목록이 비어 있어요.');
  const ids = sh.getRange(2, 3, n, 1).getValues();
  for (let i = 0; i < ids.length; i++) {
    if (String(ids[i][0]) === String(p && p.uuid)) { sh.getRange(i + 2, 1).setValue(!!p.on); return; }
  }
  throw new Error('목록에 없는 사람이에요. 목록을 새로고침해 주세요.');
}

// ---------------------------------------------------------------- 최초 설정

// Apps Script 편집기에서 한 번 실행하세요. 시트와 매일 아침 8시 알림을 만듭니다. 다시 실행해도 데이터는 지워지지 않아요.
function setup() {
  // 시트 안에서 만든 프로젝트면 그 시트를, script.google.com에서 만든 프로젝트면 새 시트를 만들어 연결해요
  let ss = SpreadsheetApp.getActiveSpreadsheet();
  if (!ss) {
    const id = props_().getProperty('SHEET_ID');
    ss = id ? SpreadsheetApp.openById(id) : SpreadsheetApp.create('우리집 물품관리');
    props_().setProperty('SHEET_ID', ss.getId());
  }
  ensureSheet_(ss, SHEET_ITEMS, ITEM_COLS);
  ensureSheet_(ss, SHEET_LOGS, LOG_COLS);
  ensureSheet_(ss, SHEET_RECIP, RECIP_COLS);
  ss.getSheetByName(SHEET_ITEMS).getRange('F:F').setNumberFormat('@'); // 유통기한이 날짜로 자동 변환되지 않게
  ensureItemHeaders_(ss.getSheetByName(SHEET_ITEMS));

  let st = ss.getSheetByName(SHEET_SETTINGS);
  if (!st) {
    st = ss.insertSheet(SHEET_SETTINGS);
    st.getRange(1, 1, 1, 3).setValues([['항목', '값', '설명']]).setFontWeight('bold');
    st.setColumnWidth(1, 150); st.setColumnWidth(2, 300); st.setColumnWidth(3, 440);
  }
  // 예전 버전에서 쓰던 '알림 이메일', 'Gemini API 키' 행은 지워요
  const labels = () => st.getDataRange().getValues().map(r => String(r[0]).trim());
  ['알림 이메일', 'Gemini API 키'].forEach(old => {
    const i = labels().indexOf(old);
    if (i > 0) st.deleteRow(i + 1);
  });
  SETTING_ROWS.forEach(row => {
    let i = labels().indexOf(row[0]);
    if (i < 0) { st.appendRow(row); i = labels().indexOf(row[0]); }
    if (row[0] !== '알림 기준 일수') st.getRange(i + 1, 2).setNumberFormat('@');
  });

  ScriptApp.getProjectTriggers()
    .filter(t => t.getHandlerFunction() === 'dailyAlert')
    .forEach(t => ScriptApp.deleteTrigger(t));
  ScriptApp.newTrigger('dailyAlert').timeBased().everyDays(1).atHour(8).inTimezone(TZ).create();

  Logger.log('설정 완료. "설정" 시트에서 가족 비밀번호와 카카오 REST API 키를 입력하세요.');
  Logger.log('구글 시트 주소: ' + ss.getUrl());
  Logger.log('배포 후 카카오에 등록할 Redirect URI: ' + (appUrl_() || '(웹 앱을 배포한 뒤 다시 확인하세요)'));
}

function ensureSheet_(ss, name, cols) {
  let sh = ss.getSheetByName(name);
  if (!sh) sh = ss.insertSheet(name);
  if (sh.getLastRow() === 0) {
    sh.getRange(1, 1, 1, cols.length).setValues([cols]).setFontWeight('bold');
    sh.setFrozenRows(1);
  }
  return sh;
}

function ss_() {
  const active = SpreadsheetApp.getActiveSpreadsheet();
  if (active) return active;
  const id = props_().getProperty('SHEET_ID');
  if (id) return SpreadsheetApp.openById(id);
  throw new Error('연결된 구글 시트가 없어요. Apps Script에서 setup()을 먼저 실행해 주세요.');
}
function sheet_(name) { return ss_().getSheetByName(name); }
function appUrl_() { return ScriptApp.getService().getUrl() || ''; }
function props_() { return PropertiesService.getScriptProperties(); }
function now_() { return Utilities.formatDate(new Date(), TZ, 'yyyy-MM-dd HH:mm'); }

// ---------------------------------------------------------------- 설정과 보안

function settings_() {
  const sh = sheet_(SHEET_SETTINGS);
  if (!sh) throw new Error('설정 시트가 없어요. Apps Script에서 setup()을 먼저 실행해 주세요.');
  const map = {};
  sh.getDataRange().getDisplayValues().forEach(r => { map[String(r[0]).trim()] = String(r[1]).trim(); });
  return {
    pin: map['가족 비밀번호'] || '',
    key: map['카카오 REST API 키'] || '',
    secret: map['카카오 Client Secret'] || '',
    days: Math.max(0, Math.min(60, Number(map['알림 기준 일수']) || 3)),
    foodKey: map['식품안전나라 인증키'] || '',
    geminiKey: map['제미나이 API 키'] || '',
  };
}

// 비밀번호 확인. 10분 안에 20번 넘게 틀리면 10분간 잠급니다.
function checkPin_(pin) {
  const s = settings_();
  if (!s.pin) return;
  const cache = CacheService.getScriptCache();
  const fails = Number(cache.get('pinFails') || 0);
  if (fails >= 20) throw new Error('LOCKED');
  if (String(pin || '') !== s.pin) {
    cache.put('pinFails', String(fails + 1), 600);
    throw new Error('AUTH');
  }
}

function withLock_(fn) {
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try { fn(); } finally { lock.releaseLock(); }
  return load_();
}

// ---------------------------------------------------------------- 읽기

function todayStr_() { return Utilities.formatDate(new Date(), TZ, 'yyyy-MM-dd'); }
function cellDate_(v) { return v instanceof Date ? Utilities.formatDate(v, TZ, 'yyyy-MM-dd') : String(v || '').trim(); }

function cats_() {
  let list = null;
  const raw = props_().getProperty('CATS_JSON');
  if (raw) { try { const a = JSON.parse(raw); if (Array.isArray(a) && a.length) list = a; } catch (e) { } }
  list = (list || DEFAULT_CATS).map(c => ({ id: String(c.id), label: String(c.label), hint: String(c.hint || '') }));
  if (!list.some(c => c.id === FALLBACK_CAT)) list.push({ id: FALLBACK_CAT, label: '기타', hint: '' });
  return list;
}
function catMap_() { const m = {}; cats_().forEach(c => { m[c.id] = c.label; }); return m; }

// 분류 추가(add) / 이름·설명 변경(edit) / 순서(up, down) / 삭제(delete) / 추천 분류로 정리(preset)
function catOp_(p) {
  p = p || {};
  const list = cats_();
  const label = String(p.label || '').trim().slice(0, 12);
  const hint = String(p.hint || '').trim().slice(0, 20);
  const idx = list.findIndex(c => c.id === String(p.id || ''));
  const needLabel = () => {
    if (!label) throw new Error('분류 이름을 입력해 주세요.');
    if (list.some((c, i) => c.label === label && i !== idx)) throw new Error('"' + label + '" 분류가 이미 있어요.');
  };
  const needIdx = () => { if (idx < 0) throw new Error('이미 삭제된 분류예요. 화면을 새로고침해 주세요.'); };
  if (p.op === 'add') {
    needLabel();
    if (list.length >= MAX_CATS) throw new Error('분류는 ' + MAX_CATS + '개까지 만들 수 있어요.');
    const fb = list.findIndex(c => c.id === FALLBACK_CAT);
    list.splice(fb >= 0 ? fb : list.length, 0, { id: 'c' + Utilities.getUuid().replace(/-/g, '').slice(0, 10), label, hint });
  } else if (p.op === 'edit') {
    needIdx(); needLabel();
    list[idx].label = label; list[idx].hint = hint;
  } else if (p.op === 'up' || p.op === 'down') {
    needIdx();
    const j = p.op === 'up' ? idx - 1 : idx + 1;
    if (j < 0 || j >= list.length) return;
    const t = list[idx]; list[idx] = list[j]; list[j] = t;
  } else if (p.op === 'delete') {
    needIdx();
    const gone = list[idx];
    const fb = list.find(c => c.id === FALLBACK_CAT);
    if (gone.id === FALLBACK_CAT) throw new Error('"' + gone.label + '" 분류는 지울 수 없어요. 분류를 지우면 그 물품들이 여기로 옮겨져요.');
    const sh = sheet_(SHEET_ITEMS);
    const n = sh.getLastRow() - 1;
    let moved = 0;
    if (n > 0) {
      const col = sh.getRange(2, 3, n, 1).getValues();
      col.forEach(r => { if (String(r[0]) === gone.id) { r[0] = FALLBACK_CAT; moved++; } });
      if (moved) sh.getRange(2, 3, n, 1).setValues(col);
    }
    list.splice(idx, 1);
    writeLog_('edit', '분류 "' + gone.label + '" 삭제', moved, '', moved ? '물품 ' + moved + '개를 "' + fb.label + '"(으)로 옮김' : '', by_(p));
  } else if (p.op === 'preset') {
    applyCatPreset_(by_(p));
    return;
  } else throw new Error('알 수 없는 분류 작업이에요.');
  props_().setProperty('CATS_JSON', JSON.stringify(list));
}

function readItems_() {
  const sh = sheet_(SHEET_ITEMS);
  const n = sh.getLastRow() - 1;
  if (n < 1) return [];
  const cm = catMap_();
  return sh.getRange(2, 1, n, ITEM_COLS.length).getValues()
    .filter(r => r[0])
    .map(r => ({
      id: String(r[0]), name: String(r[1]), category: cm[r[2]] ? String(r[2]) : FALLBACK_CAT,
      qty: Number(r[3]) || 0, unit: String(r[4] || ''), expiry: cellDate_(r[5]), memo: String(r[6] || ''),
      createdAt: Number(r[7]) || 0, updatedAt: Number(r[8]) || 0, image: cleanImage_(r[9]), spot: String(r[10] || ''), purpose: String(r[11] || ''),
    }));
}

// ---------------------------------------------------------------- 집 지도의 수납 위치

function layout_() {
  const raw = props_().getProperty('LAYOUT_JSON');
  if (!raw) return {};
  try { const o = JSON.parse(raw); return o && typeof o === 'object' ? o : {}; } catch (e) { return {}; }
}

function cleanSpots_(list) {
  if (!Array.isArray(list) || !list.length) throw new Error('방마다 위치가 하나는 있어야 해요.');
  if (list.length > MAX_SPOTS_PER_ROOM) throw new Error('한 방에는 위치를 ' + MAX_SPOTS_PER_ROOM + '개까지 만들 수 있어요.');
  const num = v => { const n = Math.round(Number(v)); if (!isFinite(n)) throw new Error('위치 좌표가 올바르지 않아요.'); return Math.max(-2000, Math.min(2000, n)); };
  const seen = {};
  return list.map(s => {
    const id = String((s && s.id) || '');
    if (!/^[A-Za-z0-9_-]{1,24}$/.test(id) || seen[id]) throw new Error('위치 정보가 올바르지 않아요. 화면을 새로고침해 주세요.');
    seen[id] = 1;
    const name = String(s.name || '').trim().slice(0, 20);
    if (!name) throw new Error('위치 이름을 입력해 주세요.');
    return { id, name, x: num(s.x), y: num(s.y), w: Math.max(8, num(s.w)), h: Math.max(8, num(s.h)) };
  });
}

// 저장할 때마다 번호(LAYOUT_REV)를 1씩 올려요. 앱은 이 번호로 예전 배치가 새 배치를 덮어쓰지 않게 막아요.
function layoutRev_() { return Number(props_().getProperty('LAYOUT_REV')) || 0; }
function saveLayout_(lay) {
  const json = JSON.stringify(lay);
  if (json.length > MAX_LAYOUT_CHARS) throw new Error('위치가 너무 많아서 저장할 수 없어요. 쓰지 않는 위치를 몇 개 지워 주세요.');
  const rev = layoutRev_() + 1;
  props_().setProperties({ LAYOUT_JSON: json, LAYOUT_REV: String(rev) });
  return rev;
}

// 위치 편집: save(방 하나의 위치 목록을 통째로 저장) / delete(위치를 지우고, 그 안의 물품을 다른 위치로 옮김)
function spotOp_(p) {
  p = p || {};
  const room = String(p.room || '');
  if (!/^[A-Za-z0-9_-]{1,24}$/.test(room)) throw new Error('방 정보가 올바르지 않아요.');
  const lock = LockService.getScriptLock();
  lock.waitLock(15000);
  try {
    const lay = layout_();
    if (p.op === 'renameRoom') { // 방(구역) 이름 바꾸기. 이름은 layout의 _names에 저장해요
      const name = String(p.name || '').trim().slice(0, 12);
      if (!name) throw new Error('방 이름을 입력해 주세요.');
      lay._names = Object.assign({}, lay._names, { [room]: name });
      const rev = saveLayout_(lay);
      return { layout: lay, layoutRev: rev };
    }
    const spots = cleanSpots_(p.spots);
    if (p.op === 'save') {
      lay[room] = spots;
      const rev = saveLayout_(lay);
      return { layout: lay, layoutRev: rev, savedRoom: room };
    }
    if (p.op === 'delete') {
      const gone = String(p.id || ''), target = String(p.target || '');
      if (spots.some(s => s.id === gone)) throw new Error('지울 위치가 아직 목록에 있어요. 화면을 새로고침해 주세요.');
      const sh = sheet_(SHEET_ITEMS);
      ensureItemHeaders_(sh);
      const n = sh.getLastRow() - 1;
      let moved = 0;
      if (n > 0) {
        const col = sh.getRange(2, 11, n, 1).getValues();
        col.forEach(r => { if (String(r[0]) === gone) { r[0] = target; moved++; } });
        if (moved) {
          if (!spots.some(s => s.id === target)) throw new Error('물품을 옮길 위치를 골라 주세요.');
          sh.getRange(2, 11, n, 1).setValues(col);
        }
      }
      lay[room] = spots;
      saveLayout_(lay);
      const tname = (spots.find(s => s.id === target) || {}).name || '';
      writeLog_('edit', '위치 "' + String(p.name || '').slice(0, 20) + '" 삭제', moved, '', moved ? '물품 ' + moved + '개를 "' + tname + '"(으)로 옮김' : '', by_(p));
    } else throw new Error('알 수 없는 위치 작업이에요.');
  } finally { lock.releaseLock(); }
  return load_();
}

function readLogs_(limit) {
  const sh = sheet_(SHEET_LOGS);
  const last = sh.getLastRow();
  const n = Math.min(limit, last - 1);
  if (n < 1) return [];
  return sh.getRange(last - n + 1, 1, n, LOG_COLS.length).getValues().reverse()
    .map(r => ({ at: Number(r[0]) || 0, type: String(r[1]), itemName: String(r[2]), qty: Number(r[3]) || 0,
                 unit: String(r[4] || ''), note: String(r[5] || ''), by: String(r[6] || '') }));
}

function load_() {
  ensureCatPreset_(); // 새 분류 목록으로 한 번 자동 정리
  const s = settings_();
  return { items: readItems_(), logs: readLogs_(30), today: todayStr_(), appUrl: appUrl_(), pinIsDefault: s.pin === DEFAULT_PIN, alertDays: s.days, cats: cats_(), layoutRev: layoutRev_(), layout: layout_() }; // 번호를 먼저 읽어야 새 배치를 예전 번호로 받는 일이 없어요
}

// ---------------------------------------------------------------- 물품 검색 (이름 + 사진 자동 입력)
// 이름 후보
//   · 식품안전나라 인증키가 있으면: 식약처 '유통바코드'(I2570)에서 한국 가공식품 이름을 찾아요.
//   · 없으면: Open Food Facts(해외 식품 공개 DB, 한국 제품은 일부만 있어요).
// 사진 후보: 다음(카카오) 이미지 검색. 알림에 쓰는 '카카오 REST API 키'를 그대로 써요.
// 고른 사진은 서버가 받아서 돌려주고, 작게 줄이는 일은 앱 화면(브라우저)에서 해요.
const IMG_HOST_RE = /^https:\/\/[\w.-]+\.(kakaocdn\.net|daumcdn\.net|openfoodfacts\.org|openfoodfacts\.net)\//;
function plain_(s) {
  return String(s || '').replace(/<[^>]*>/g, '')
    .replace(/&(amp|lt|gt|quot|apos|#39);/g, (m, k) => ({ amp: '&', lt: '<', gt: '>', quot: '"', apos: "'", '#39': "'" }[k]))
    .replace(/\s+/g, ' ').trim();
}
// 여러 곳에 동시에 물어보되, 한 곳이 연결 오류여도 나머지 결과는 살려요
function fetchSafe_(reqs) {
  try { return UrlFetchApp.fetchAll(reqs); } catch (e) { /* 한 곳이 실패하면 하나씩 다시 */ }
  return reqs.map(r => {
    const o = Object.assign({}, r); delete o.url;
    try { return UrlFetchApp.fetch(r.url, o); } catch (e) { return { getResponseCode: () => 0, getContentText: () => '' }; }
  });
}
function kakaoImageReq_(q, kkey) {
  return {
    url: 'https://dapi.kakao.com/v2/search/image?size=10&sort=accuracy&query=' + encodeURIComponent(q),
    muteHttpExceptions: true, headers: { Authorization: 'KakaoAK ' + kkey },
  };
}
function parseKakaoImages_(res, out) {
  const code = res.getResponseCode();
  if (code === 200) {
    out.photos = (JSON.parse(res.getContentText()).documents || []).map(d => ({
      image: String(d.thumbnail_url || '').replace(/^http:/, 'https:'), site: plain_(d.display_sitename || '').slice(0, 20),
    })).filter(d => IMG_HOST_RE.test(d.image)).slice(0, 8);
    return true;
  }
  if (code === 401 || code === 403) out.kakaoErr = '카카오 REST API 키가 맞지 않아서 사진 후보는 못 가져왔어요.';
  return false;
}
function productSearch_(p) {
  const q = String((p && p.q) || '').trim().slice(0, 40);
  const s = settings_();
  if (q.length < 2) return { results: [], photos: [], hasKakao: !!s.key, hasFood: !!s.foodKey };
  const cache = CacheService.getScriptCache();
  const mode = (s.key ? 'k' : 'o') + (s.foodKey ? 'f' : 'o');
  const ck = 'ps3' + mode + '_' + Utilities.base64EncodeWebSafe(Utilities.newBlob(q).getBytes()).slice(0, 200);
  const hit = cache.get(ck);
  if (hit) return JSON.parse(hit);
  const reqs = [];
  if (s.foodKey) {
    reqs.push({
      url: 'http://openapi.foodsafetykorea.go.kr/api/' + s.foodKey + '/I2570/json/1/12/PRDT_NM=' + encodeURIComponent(q),
      muteHttpExceptions: true,
    });
  } else {
    reqs.push({
      url: 'https://world.openfoodfacts.org/cgi/search.pl?search_simple=1&action=process&json=1&page_size=12' +
        '&fields=product_name,product_name_ko,brands,image_front_small_url,image_small_url&search_terms=' + encodeURIComponent(q),
      muteHttpExceptions: true, headers: { 'User-Agent': 'HomeExpiryApp/1.0 (personal use)' },
    });
  }
  if (s.key) reqs.push(kakaoImageReq_(q, s.key));
  const res = fetchSafe_(reqs); // 두 곳을 동시에 물어봐요
  const out = { results: [], photos: [], hasKakao: !!s.key, hasFood: !!s.foodKey };
  let okCount = 0;
  const seen = {};
  if (s.foodKey) {
    if (res[0].getResponseCode() === 200) {
      const body = JSON.parse(res[0].getContentText());
      const node = body.I2570 || {};
      const code = String(((node.RESULT || body.RESULT) || {}).CODE || ''); // 오류일 때는 RESULT가 바깥에 올 수 있어요
      if (code === 'INFO-000' || code === 'INFO-200') {
        okCount++;
        out.results = (node.row || []).map(r => ({
          name: plain_(r.PRDT_NM).slice(0, 60), brand: plain_(r.CMPNY_NM).slice(0, 30), image: '',
        })).filter(r => r.name && !seen[r.name] && (seen[r.name] = 1)).slice(0, 8);
      } else if (code) {
        const FOOD_ERR = {
          'INFO-100': '식품안전나라 인증키가 맞지 않아요. ⚙️ 설정에서 키를 다시 확인해 주세요.',
          'INFO-110': '인증키는 맞는데 「유통바코드」 서비스 이용신청이 안 되어 있어요. 설치 안내 8단계의 4번을 해 주세요.',
          'INFO-120': '「유통바코드」 서비스 신청 상태가 유효하지 않아요. 식품안전나라 인증키 신청 현황에서 확인해 주세요.',
          'INFO-300': '식품안전나라 하루 호출 한도를 넘었어요. 내일 다시 쓸 수 있어요.',
          'INFO-400': '식품안전나라에서 이 키의 권한이 없다고 해요. 인증키 신청 현황을 확인해 주세요.',
          'INFO-500': '식품안전나라가 잠시 바빠요. 잠시 후 다시 해 주세요.',
          'INFO-600': '식품안전나라 인증키가 만료됐어요. 새로 신청해 주세요.',
        };
        out.foodErr = FOOD_ERR[code] || ('식품안전나라 응답 오류 (' + code + ')');
      }
    }
  } else if (res[0].getResponseCode() === 200) {
    okCount++;
    out.results = (JSON.parse(res[0].getContentText()).products || []).map(it => {
      const base = plain_(it.product_name_ko || it.product_name || '');
      const brand = plain_(String(it.brands || '').split(',')[0]);
      const name = (brand && base && base.indexOf(brand) < 0 ? brand + ' ' : '') + base;
      return { name: name.slice(0, 60), brand, image: String(it.image_front_small_url || it.image_small_url || '').replace(/^http:/, 'https:') };
    }).filter(r => r.name && !seen[r.name] && (seen[r.name] = 1)).slice(0, 8);
  }
  if (s.key && res[1] && parseKakaoImages_(res[1], out)) okCount++;
  if (!okCount && !out.foodErr && !out.kakaoErr) throw new Error('검색 서버가 바빠요. 잠시 후 다시 해 주세요.');
  if ((out.results.length || out.photos.length) && !out.foodErr && !out.kakaoErr) cache.put(ck, JSON.stringify(out), 6 * 3600); // 오류 안내는 저장하지 않아요
  return out;
}
// 고른 이름으로 사진 후보만 다시 찾아요 (식약처에서 고른 제품은 사진이 없어서)
function photoSearch_(p) {
  const q = String((p && p.q) || '').trim().slice(0, 60);
  const kkey = settings_().key;
  const out = { photos: [], hasKakao: !!kkey };
  if (q.length < 2 || !kkey) return out;
  const cache = CacheService.getScriptCache();
  const ck = 'pp3_' + Utilities.base64EncodeWebSafe(Utilities.newBlob(q).getBytes()).slice(0, 200);
  const hit = cache.get(ck);
  if (hit) return JSON.parse(hit);
  parseKakaoImages_(fetchSafe_([kakaoImageReq_(q, kkey)])[0], out);
  if (out.photos.length) cache.put(ck, JSON.stringify(out), 6 * 3600);
  return out;
}
// 고른 사진을 서버가 받아서 data URL로 돌려줘요. 허용한 이미지 서버 주소만 가져와요.
// ---------------------------------------------------------------- 사진으로 제품명·유통기한 읽기 (Gemini)

const MAX_SCAN_B64 = 3000000; // 사진 글자 수 한도 (약 2.2MB)
const LABEL_SCHEMA = {
  type: 'OBJECT',
  properties: {
    name: { type: 'STRING' }, expiry: { type: 'STRING' }, label: { type: 'STRING' }, madeDate: { type: 'STRING' },
    shelfMonths: { type: 'NUMBER' }, shelfDays: { type: 'NUMBER' }, note: { type: 'STRING' },
  },
  required: ['name', 'expiry', 'label', 'madeDate', 'shelfMonths', 'shelfDays', 'note'],
};
const LABEL_PROMPT = '이 사진은 식품이나 생활용품 포장의 라벨이에요. 제품명과 소비기한(유통기한)을 읽어 JSON으로 알려 주세요.\n' +
  '규칙:\n' +
  '1. 날짜는 모두 YYYY-MM-DD 형식으로 써요. 연도가 두 자리면 앞에 20을 붙여요. (예: 26.12.10 → 2026-12-10)\n' +
  '2. expiry에는 "소비기한", "유통기한", "EXP", "Best before", "USE BY", "까지" 옆에 적힌 날짜만 넣어요. 제조일, 생산일, MFG, 포장일은 expiry가 아니에요.\n' +
  '3. 제조일(madeDate)과 "제조일로부터 N개월(또는 N일)"만 적혀 있고 소비기한 날짜가 없으면 expiry는 비워 두고 madeDate와 shelfMonths(또는 shelfDays)를 채워요.\n' +
  '4. 날짜가 여러 개면 소비기한·유통기한 표시가 붙은 날짜를 골라요. 월과 일의 순서가 헷갈리면 연.월.일 순서(한국식)로 읽고 note에 적어요.\n' +
  '5. 글자가 흐리거나 확실하지 않으면 추측하지 말고 빈 문자열(숫자는 0)로 두고, note에 이유를 한국어 한 문장으로 적어요.\n' +
  '6. name에는 브랜드와 제품명을 짧게(예: 서울우유 흰우유 1L) 적고, 용량이 보이면 함께 적어요. 라벨이 아니면 모두 비워 두세요.';

function geminiLabel_(key, img, mime) {
  const body = {
    contents: [{ parts: [{ text: LABEL_PROMPT }, { inline_data: { mime_type: mime, data: img } }] }],
    generationConfig: { temperature: 0, responseMimeType: 'application/json', responseSchema: LABEL_SCHEMA },
  };
  const custom = String(props_().getProperty('GEMINI_MODEL') || '').trim();
  const models = (custom ? [custom] : []).concat(['gemini-flash-lite-latest', 'gemini-2.5-flash', 'gemini-flash-latest']);
  let last = '';
  for (let i = 0; i < models.length; i++) {
    const res = UrlFetchApp.fetch('https://generativelanguage.googleapis.com/v1beta/models/' + models[i] + ':generateContent',
      { method: 'post', contentType: 'application/json', headers: { 'x-goog-api-key': key }, payload: JSON.stringify(body), muteHttpExceptions: true });
    const code = res.getResponseCode(), text = res.getContentText();
    if (code === 200) {
      let j = null; try { j = JSON.parse(text); } catch (e) { }
      const t = j && j.candidates && j.candidates[0] && j.candidates[0].content && j.candidates[0].content.parts && j.candidates[0].content.parts.map(x => x.text || '').join('');
      if (t) { try { return JSON.parse(t); } catch (e) { last = 'EMPTY'; continue; } }
      last = 'EMPTY'; continue;
    }
    last = String(code);
    if (code === 401 || code === 403) throw new Error('KEY');
    if (code === 400 && /API key|API_KEY/i.test(text)) throw new Error('KEY');
    // 404(모델 없음), 429(한도), 5xx(서버 바쁨)은 다음 모델로 넘어가요
  }
  throw new Error('AI_' + last);
}

function normDate_(s) {
  s = String(s || '').trim(); if (!s) return '';
  let m = /^(\d{4})\s*[-./년]\s*(\d{1,2})\s*[-./월]\s*(\d{1,2})/.exec(s), y, mo, d;
  if (m) { y = +m[1]; mo = +m[2]; d = +m[3]; }
  else if ((m = /^(\d{2})\s*[-./]\s*(\d{1,2})\s*[-./]\s*(\d{1,2})$/.exec(s))) { y = 2000 + +m[1]; mo = +m[2]; d = +m[3]; }
  else if ((m = /^(\d{4})(\d{2})(\d{2})$/.exec(s))) { y = +m[1]; mo = +m[2]; d = +m[3]; }
  else return '';
  const t = new Date(Date.UTC(y, mo - 1, d));
  if (y < 2000 || y > 2100 || t.getUTCFullYear() !== y || t.getUTCMonth() !== mo - 1 || t.getUTCDate() !== d) return '';
  return y + '-' + ('0' + mo).slice(-2) + '-' + ('0' + d).slice(-2);
}
function addToDate_(ymd, months, days) {
  const p = ymd.split('-').map(Number); let y = p[0], mo = p[1] - 1 + (months || 0); y += Math.floor(mo / 12); mo = ((mo % 12) + 12) % 12;
  const last = new Date(Date.UTC(y, mo + 1, 0)).getUTCDate(); // 달이 짧으면 그 달의 마지막 날로
  const t = new Date(Date.UTC(y, mo, Math.min(p[2], last) + (days || 0)));
  return t.getUTCFullYear() + '-' + ('0' + (t.getUTCMonth() + 1)).slice(-2) + '-' + ('0' + t.getUTCDate()).slice(-2);
}

function scanLabel_(p) {
  const key = String(settings_().geminiKey || props_().getProperty('GEMINI_KEY') || '').trim();
  if (!key) throw new Error('사진 인식을 쓰려면 Gemini 키가 필요해요. 앱의 더보기 → 사진 인식에서 키를 넣어 주세요.');
  const img = String((p && p.image) || '').replace(/^data:[^,]*,/, '').replace(/\s+/g, '');
  if (img.length < 20) throw new Error('사진을 읽지 못했어요. 다시 찍어 주세요.');
  if (img.length > MAX_SCAN_B64) throw new Error('사진이 너무 커요. 다시 찍어 주세요.');
  const mime = /^iVBOR/.test(img) ? 'image/png' : /^UklGR/.test(img) ? 'image/webp' : 'image/jpeg';
  let r;
  try { r = geminiLabel_(key, img, mime); }
  catch (e) {
    const m = String(e.message || e);
    if (m === 'KEY') throw new Error('Gemini 키가 맞지 않아요. 더보기 → 사진 인식에서 키를 다시 확인해 주세요.');
    if (m === 'AI_429') throw new Error('지금 사진 인식 사용량이 많아요. 잠시 후 다시 해 주세요. (무료 키는 하루 사용 한도가 있어요)');
    if (m === 'AI_EMPTY') throw new Error('사진에서 글자를 읽지 못했어요. 라벨이 잘 보이게 가까이에서 다시 찍어 주세요.');
    throw new Error('사진 인식 서버가 바빠요. 잠시 후 다시 해 주세요. (' + m.replace('AI_', '') + ')');
  }
  const out = { name: plain_(r.name).slice(0, 60), expiry: normDate_(r.expiry), label: plain_(r.label).slice(0, 20), madeDate: normDate_(r.madeDate), computed: false, note: plain_(r.note).slice(0, 120), today: todayStr_() };
  const sm = Math.max(0, Math.min(120, Math.floor(Number(r.shelfMonths) || 0))), sd = Math.max(0, Math.min(3650, Math.floor(Number(r.shelfDays) || 0)));
  if (!out.expiry && out.madeDate && (sm || sd)) { out.expiry = addToDate_(out.madeDate, sm, sd); out.computed = true; out.label = '제조일 + ' + (sm ? sm + '개월' : sd + '일'); }
  out.expired = !!out.expiry && out.expiry < out.today;
  return out;
}

function productImage_(p) {
  const url = String((p && p.url) || '').trim().replace(/^http:/, 'https:');
  if (!IMG_HOST_RE.test(url) || url.length > 600) throw new Error('가져올 수 없는 사진 주소예요.');
  const res = UrlFetchApp.fetch(url, { muteHttpExceptions: true, followRedirects: true });
  if (res.getResponseCode() !== 200) throw new Error('사진을 가져오지 못했어요.');
  const blob = res.getBlob();
  const type = String(blob.getContentType() || '').toLowerCase();
  const bytes = blob.getBytes();
  if (!/^image\/(jpeg|png|webp|gif)$/.test(type)) throw new Error('사진 형식이 맞지 않아요.');
  if (bytes.length > 700000) throw new Error('사진이 너무 커요.');
  return { dataUrl: 'data:' + type + ';base64,' + Utilities.base64Encode(bytes) };
}

// ---------------------------------------------------------------- 쓰기

function clean_(p) {
  p = p || {};
  const name = String(p.name || '').trim().slice(0, 60);
  if (!name) throw new Error('물품 이름을 입력해 주세요.');
  const expiry = String(p.expiry || '');
  if (expiry && !/^\d{4}-\d{2}-\d{2}$/.test(expiry)) throw new Error('유통기한 날짜가 올바르지 않아요.'); // 비워 두면 '기한 없음'
  const spot = String(p.spot || '');
  const imgIn = String(p.image || '').trim();
  const image = cleanImage_(imgIn);
  if (imgIn && !image) throw new Error('사진이 너무 커서 저장하지 못했어요. 다른 사진을 골라 주세요.'); // 사진이 말없이 사라지지 않게
  return {
    name, expiry,
    spot: /^[A-Za-z0-9_-]{1,24}$/.test(spot) ? spot : '',
    category: catMap_()[p.category] ? p.category : FALLBACK_CAT,
    qty: Math.max(0, Math.floor(Number(p.qty) || 0)),
    unit: String(p.unit || '개').trim().slice(0, 10) || '개',
    memo: String(p.memo || '').trim().slice(0, 100),
    purpose: String(p.purpose || '').trim().slice(0, 30),
    image,
  };
}
// 물품 사진: 앱에서 작게 줄인 사진(data:image/jpeg;base64,...)만 저장해요 (한 장에 보통 5~10KB)
const MAX_IMAGE_DATA = 40000;
function cleanImage_(v) {
  const s = String(v || '').trim();
  return s.length <= MAX_IMAGE_DATA && /^data:image\/(jpeg|png|webp);base64,[A-Za-z0-9+/=]+$/.test(s) ? s : '';
}
// 예전 버전 시트에는 image, spot 열 제목이 없을 수 있어서 채워 줘요
function ensureItemHeaders_(sh) {
  if (sh.getMaxColumns() < ITEM_COLS.length) sh.insertColumnsAfter(sh.getMaxColumns(), ITEM_COLS.length - sh.getMaxColumns());
  const c = sh.getRange(1, 10, 1, 3);
  const v = c.getValues()[0];
  if (String(v[0]) !== 'image' || String(v[1]) !== 'spot' || String(v[2]) !== 'purpose') c.setValues([['image', 'spot', 'purpose']]);
}
function by_(p) { return String((p && p.by) || '').trim().slice(0, 20); }

function findRow_(id) {
  const sh = sheet_(SHEET_ITEMS);
  const n = sh.getLastRow() - 1;
  if (n < 1 || !id) return null;
  const ids = sh.getRange(2, 1, n, 1).getValues();
  for (let i = 0; i < ids.length; i++) if (String(ids[i][0]) === String(id)) return { sh, row: i + 2 };
  return null;
}
function rowValues_(sh, row) { return sh.getRange(row, 1, 1, ITEM_COLS.length).getValues()[0]; }

function writeLog_(type, itemName, qty, unit, note, by) {
  const sh = sheet_(SHEET_LOGS);
  sh.appendRow([Date.now(), type, itemName, qty, unit, note || '', by || '']);
  const extra = sh.getLastRow() - 1 - MAX_LOG_ROWS;
  if (extra > 100) sh.deleteRows(2, extra);
}

function addItem_(p) {
  const it = clean_(p);
  const now = Date.now();
  const sh = sheet_(SHEET_ITEMS);
  ensureItemHeaders_(sh);
  sh.appendRow([Utilities.getUuid(), it.name, it.category, it.qty, it.unit, it.expiry, it.memo, now, now, it.image, it.spot, it.purpose]);
  writeLog_('add', it.name, it.qty, it.unit, '', by_(p));
}

// 엑셀 업로드: 여러 물품을 한 번에 시트에 붙여요 (한 줄씩 쓰는 것보다 훨씬 빨라요)
const MAX_BULK = 500;
function bulkAdd_(p) {
  const list = (p && p.items) || [];
  if (!Array.isArray(list) || !list.length) throw new Error('등록할 물품이 없어요.');
  if (list.length > MAX_BULK) throw new Error('한 번에 ' + MAX_BULK + '개까지 처리할 수 있어요. 파일을 나눠서 올려 주세요.');
  const now = Date.now();
  const sh = sheet_(SHEET_ITEMS);
  ensureItemHeaders_(sh);
  const n = sh.getLastRow() - 1;
  const rowOf = {};
  if (n >= 1) sh.getRange(2, 1, n, 1).getValues().forEach((r, i) => { rowOf[String(r[0])] = i; });
  const adds = [], upds = [];
  list.forEach((raw, i) => {
    let it;
    try { it = clean_(Object.assign({}, raw, { image: '' })); }
    catch (e) { throw new Error((i + 1) + '번째 물품: ' + e.message); }
    // id가 있고 시트에 아직 있으면 그 물품을 업데이트(사진·등록일·이름·위치는 그대로), 아니면 새로 등록
    const at = raw && raw.id != null && rowOf[String(raw.id)] !== undefined ? rowOf[String(raw.id)] : -1;
    if (at >= 0) upds.push({ at, it }); else adds.push(it);
  });
  if (upds.length) {
    const r1 = sh.getRange(2, 3, n, 7), v1 = r1.getValues();   // 분류 · 수량 · 단위 · 유통기한 · 메모 · 등록시각 · 수정시각
    const r2 = sh.getRange(2, 12, n, 1), v2 = r2.getValues();  // 용도
    upds.forEach((u, k) => {
      const row = v1[u.at];
      row[0] = u.it.category; row[1] = u.it.qty; row[2] = u.it.unit; row[3] = u.it.expiry; row[4] = u.it.memo; row[6] = now + k;
      v2[u.at][0] = u.it.purpose;
    });
    r1.setValues(v1); r2.setValues(v2);
  }
  if (adds.length) {
    const rows = adds.map((it, i) => [Utilities.getUuid(), it.name, it.category, it.qty, it.unit, it.expiry, it.memo, now + i, now + i, '', it.spot, it.purpose]);
    sh.getRange(sh.getLastRow() + 1, 1, rows.length, ITEM_COLS.length).setValues(rows);
  }
  const parts = [];
  if (adds.length) parts.push('엑셀로 ' + adds.length + '개 등록');
  if (upds.length) parts.push('엑셀로 ' + upds.length + '개 업데이트');
  writeLog_(adds.length ? 'add' : 'edit', parts.join(', '), adds.length + upds.length, '', '', by_(p));
}

function updateItem_(p) {
  const f = findRow_(p && p.id);
  if (!f) throw new Error('이미 삭제된 물품이에요. 화면을 새로고침해 주세요.');
  const it = clean_(p);
  const old = rowValues_(f.sh, f.row);
  ensureItemHeaders_(f.sh);
  f.sh.getRange(f.row, 2, 1, 11).setValues([[it.name, it.category, it.qty, it.unit, it.expiry, it.memo, old[7], Date.now(), it.image, it.spot, it.purpose]]);
  const diff = it.qty - (Number(old[3]) || 0);
  if (diff > 0) writeLog_('in', it.name, diff, it.unit, '', by_(p));
  else if (diff < 0) writeLog_('out', it.name, -diff, it.unit, '', by_(p));
  else writeLog_('edit', it.name, it.qty, it.unit, '', by_(p));
}

function moveItem_(p) {
  const f = findRow_(p && p.id);
  if (!f) throw new Error('이미 삭제된 물품이에요. 화면을 새로고침해 주세요.');
  const r = rowValues_(f.sh, f.row);
  const name = String(r[1]), unit = String(r[4] || ''), cur = Number(r[3]) || 0;
  const n = Math.floor(Number(p.n) || 0);
  if (n < 1) throw new Error('1 이상의 수량을 입력해 주세요.');
  if (p.type === 'in') {
    f.sh.getRange(f.row, 4).setValue(cur + n);
    let note = '';
    if (/^\d{4}-\d{2}-\d{2}$/.test(String(p.newExpiry || ''))) {
      f.sh.getRange(f.row, 6).setValue(p.newExpiry);
      note = '유통기한 ' + p.newExpiry.replace(/-/g, '.');
    }
    f.sh.getRange(f.row, 9).setValue(Date.now());
    writeLog_('in', name, n, unit, note, by_(p));
  } else if (p.type === 'out') {
    if (n > cur) throw new Error('남은 수량(' + cur + ')보다 많이 출고할 수 없어요.');
    if (cur - n === 0 && p.removeIfZero) {
      f.sh.deleteRow(f.row);
      writeLog_('used', name, n, unit, '', by_(p));
    } else {
      f.sh.getRange(f.row, 4).setValue(cur - n);
      f.sh.getRange(f.row, 9).setValue(Date.now());
      writeLog_('out', name, n, unit, '', by_(p));
    }
  } else throw new Error('입고 또는 출고만 할 수 있어요.');
}

function deleteItem_(p) {
  const f = findRow_(p && p.id);
  if (!f) return;
  const r = rowValues_(f.sh, f.row);
  f.sh.deleteRow(f.row);
  writeLog_('delete', String(r[1]), Number(r[3]) || 0, String(r[4] || ''), '', by_(p));
}

// ---------------------------------------------------------------- 카카오 연결

// 연결 페이지가 비밀번호 확인 후 호출. 카카오 로그인 주소를 돌려줘요.
function kakaoAuthUrl(pin, role) {
  checkPin_(pin);
  const s = settings_();
  if (!s.key) throw new Error('아직 카카오 연결 준비가 안 됐어요. 관리자가 카카오 개발자 앱을 만든 뒤, 앱 아래쪽 ⚙️ 설정 → 카카오 연결에 REST API 키를 저장해야 해요.');
  if (role !== 'sender' && role !== 'join') throw new Error('잘못된 요청이에요.');
  const state = role + '-' + Utilities.getUuid();
  CacheService.getScriptCache().put('ks_' + state, role, 600);
  const url = 'https://kauth.kakao.com/oauth/authorize?response_type=code' +
    '&client_id=' + encodeURIComponent(s.key) +
    '&redirect_uri=' + encodeURIComponent(appUrl_()) +
    '&scope=' + encodeURIComponent(KAKAO_SCOPE) +
    '&state=' + encodeURIComponent(state);
  const info = { url: url };
  if (role === 'sender') {
    info.redirect = appUrl_();
    info.connected = !!props_().getProperty('KAKAO_REFRESH');
    info.status = props_().getProperty('KAKAO_STATUS') || '';
    info.recipients = readRecipients_().filter(r => r.on).map(r => r.name);
  }
  return info;
}

function kakaoCallback_(p) {
  const cache = CacheService.getScriptCache();
  const role = p.state ? cache.get('ks_' + p.state) : null;
  if (!role) return page_('연결 시간이 지났어요', '앱에서 처음부터 다시 시도해 주세요.');
  cache.remove('ks_' + p.state);
  if (p.error) {
    if (role === 'join') cache.put('kr_' + p.state, JSON.stringify({ ok: false, message: '카카오 승인을 취소했어요. 알림을 받으려면 다시 눌러서 동의해 주세요.' }), 600);
    return page_('카카오 연결을 취소했어요', p.error_description || '필요한 항목에 동의해야 알림을 받을 수 있어요.');
  }
  try {
    const t = kakaoToken_({ grant_type: 'authorization_code', redirect_uri: appUrl_(), code: p.code });
    if (role === 'sender') {
      props_().setProperty('KAKAO_REFRESH', t.refresh_token);
      props_().deleteProperty('KAKAO_SENDER_ID');
      const n = syncFriends_(t.access_token);
      setStatus_('보내는 계정 연결됨');
      return page_('보내는 계정을 연결했어요',
        '앱에 등록한 카톡 친구 ' + n + '명을 불러왔어요. 앱의 ⚙️ 설정 → 알림 받을 사람에서 확인할 수 있어요. 아직 등록하지 않은 가족은 앱 아래쪽 "카톡 알림 받기"를 눌러 등록하면 돼요.');
    }
    let res;
    try { res = joinWithToken_(t.access_token); }
    catch (e) { res = { ok: false, message: String((e && e.message) || e) }; }
    cache.put('kr_' + p.state, JSON.stringify(res), 600);
    return res.ok
      ? page_('알림 등록을 마쳤어요', res.message + ' 이 창을 닫고 앱으로 돌아가 주세요.')
      : page_('알림 등록을 하지 못했어요', res.message + ' (이 창을 닫고 앱으로 돌아가 주세요.)');
  } catch (e) {
    return page_('카카오 연결에 실패했어요', String(e.message || e));
  }
}

// 앱의 "알림 받기"로 카카오 동의 화면을 열어요. 동의 화면은 친구목록·메시지 항목을 직접 요청해서(이용 중 동의) 승인하게 해요.
// 돌려주는 state는 앱이 나중에 결과를 물어볼 때 써요.
function kakaoStart_() {
  const s = settings_();
  if (!s.key) throw new Error('아직 카카오 연결 준비가 안 됐어요. 관리자가 앱 아래쪽 ⚙️ 설정 → 카카오 연결에 REST API 키를 저장해야 해요.');
  const state = 'join-' + Utilities.getUuid();
  CacheService.getScriptCache().put('ks_' + state, 'join', 600);
  const url = 'https://kauth.kakao.com/oauth/authorize?response_type=code' +
    '&client_id=' + encodeURIComponent(s.key) +
    '&redirect_uri=' + encodeURIComponent(appUrl_()) +
    '&scope=' + encodeURIComponent(KAKAO_SCOPE) +
    '&state=' + encodeURIComponent(state);
  return { url: url, state: state };
}

// 승인이 끝났는지 앱이 물어봐요. 끝났으면 결과와 최신 알림 목록을 줘요.
function kakaoResult_(p) {
  const state = String((p && p.state) || '');
  if (!/^join-[0-9a-f-]{36}$/.test(state)) throw new Error('잘못된 요청이에요.');
  const raw = CacheService.getScriptCache().get('kr_' + state);
  if (!raw) return { done: false };
  const r = JSON.parse(raw);
  return Object.assign({ done: true }, r, r.ok ? { view: settingsView_() } : {});
}

// 승인한 사람의 액세스 토큰으로 누구인지 확인하고, 보내는 계정의 친구 목록에서 찾아 자동으로 받기를 켜요.
function joinWithToken_(at) {
  at = String(at || '');
  if (!at) throw new Error('카카오 승인 정보를 받지 못했어요. 다시 눌러 주세요.');
  const me = kapi_('get', 'https://kapi.kakao.com/v2/user/me', at);
  const myId = String(me.id || '');
  if (!myId) throw new Error('카카오 계정을 확인하지 못했어요. 다시 눌러 주세요.');
  // 필요한 동의 항목을 모두 체크했는지 확인해요 (카카오가 동의 내역을 알려주지 않으면 그냥 넘어가요)
  let missing = [];
  try {
    const sc = kapi_('get', 'https://kapi.kakao.com/v2/user/scopes', at).scopes || [];
    missing = KAKAO_SCOPE.split(',').filter(k => sc.some(s => s.id === k && !s.agreed));
  } catch (e) { missing = []; }
  if (missing.length) {
    throw new Error('카카오 동의 화면에서 "친구 목록"과 "카카오톡 메시지"를 모두 체크해야 알림을 받을 수 있어요. 카카오톡 설정 → 카카오계정 → 연결된 서비스 관리에서 이 앱 연결을 끊고 다시 눌러 주세요.');
  }
  const access = senderAccess_();
  const p0 = props_();
  let senderId = p0.getProperty('KAKAO_SENDER_ID');
  if (!senderId) { senderId = String(kapi_('get', 'https://kapi.kakao.com/v2/user/me', access).id || ''); if (senderId) p0.setProperty('KAKAO_SENDER_ID', senderId); }
  if (senderId && senderId === myId) {
    p0.setProperty('KAKAO_SELF', '1');
    setStatus_('보내는 계정 본인도 알림을 받도록 켰어요');
    return { ok: true, self: true, name: '나 (보내는 계정)', message: '보내는 계정이라서 "나에게 보내기"로 알림이 오도록 켰어요.' };
  }
  syncFriends_(access);
  const sh = sheet_(SHEET_RECIP), n = sh.getLastRow() - 1;
  const rows = n > 0 ? sh.getRange(2, 1, n, 5).getValues() : [];
  for (let i = 0; i < rows.length; i++) {
    if (String(rows[i][4]) === myId) {
      sh.getRange(i + 2, 1).setValue(true);
      setStatus_(String(rows[i][1]) + ' 님이 알림 목록에 추가됐어요');
      return { ok: true, name: String(rows[i][1]), message: String(rows[i][1]) + ' 님이 알림 목록에 추가됐어요. 다음 알림부터 카톡이 와요.' };
    }
  }
  throw new Error('보내는 카카오 계정의 카톡 친구가 아니라서 목록에 넣지 못했어요. 보내는 분과 카카오톡에서 친구가 된 뒤 다시 눌러 주세요.');
}

function kakaoToken_(params) {
  const s = settings_();
  if (!s.key) throw new Error('앱 아래쪽 ⚙️ 설정 → 카카오 연결에 REST API 키를 먼저 저장해 주세요.');
  const payload = Object.assign({ client_id: s.key }, params);
  if (s.secret) payload.client_secret = s.secret;
  const res = UrlFetchApp.fetch('https://kauth.kakao.com/oauth/token', { method: 'post', payload: payload, muteHttpExceptions: true });
  const body = JSON.parse(res.getContentText() || '{}');
  if (res.getResponseCode() !== 200) throw new Error('카카오 인증 실패: ' + (body.error_description || body.error || res.getResponseCode()));
  return body;
}

function senderAccess_() {
  const rt = props_().getProperty('KAKAO_REFRESH');
  if (!rt) throw new Error('보내는 카카오 계정이 아직 연결되지 않았어요. 앱 아래쪽 "카톡 발신 설정"에서 연결해 주세요.');
  const t = kakaoToken_({ grant_type: 'refresh_token', refresh_token: rt });
  if (t.refresh_token) props_().setProperty('KAKAO_REFRESH', t.refresh_token); // 만료가 가까우면 새 토큰이 와요
  return t.access_token;
}

function kapi_(method, url, access, payload) {
  const opt = { method: method, headers: { Authorization: 'Bearer ' + access }, muteHttpExceptions: true };
  if (payload) opt.payload = payload;
  const res = UrlFetchApp.fetch(url, opt);
  const body = JSON.parse(res.getContentText() || '{}');
  if (res.getResponseCode() !== 200) throw new Error('카카오 API 오류: ' + (body.msg || body.error_description || res.getResponseCode()));
  return body;
}

// 보내는 계정의 친구 중 앱에 등록한 사람을 '카톡 받는 사람' 시트에 반영. 체크 상태는 유지해요.
function syncFriends_(access) {
  let friends = [];
  for (let offset = 0, i = 0; i < 10; i++, offset += 100) {
    const el = kapi_('get', 'https://kapi.kakao.com/v1/api/talk/friends?limit=100&offset=' + offset, access).elements || [];
    friends = friends.concat(el);
    if (el.length < 100) break;
  }
  const sh = sheet_(SHEET_RECIP);
  const n = sh.getLastRow() - 1;
  const rows = n > 0 ? sh.getRange(2, 1, n, 5).getValues() : [];
  const at = {};
  rows.forEach((r, i) => { at[String(r[2])] = i; });
  const now = now_();
  friends.forEach(f => {
    const name = f.profile_nickname || '(이름 없음)';
    const kid = f.id == null ? '' : String(f.id);
    if (f.uuid in at) { rows[at[f.uuid]][1] = name; rows[at[f.uuid]][3] = now; if (kid) rows[at[f.uuid]][4] = kid; }
    else { rows.push([true, name, f.uuid, now, kid]); at[f.uuid] = rows.length - 1; } // 새로 등록한 사람은 자동으로 받기 켬
  });
  if (rows.length) {
    sh.getRange(2, 1, rows.length, 5).setValues(rows);
    sh.getRange(2, 1, rows.length, 1).insertCheckboxes();
    if (!sh.getRange(1, 5).getValue()) sh.getRange(1, 5).setValue('카카오 회원번호').setFontWeight('bold');
  }
  syncFriends_.current = friends.map(f => f.uuid);
  syncFriends_.names = friends.map(f => f.profile_nickname || '(이름 없음)');
  // 카카오가 방금 알려준 친구 목록. 받는 사람 목록에 '지금 카카오 목록에 없음' 표시를 하는 데 써요.
  props_().setProperty('KAKAO_LIVE', JSON.stringify({ at: now, uuids: friends.map(f => f.uuid).slice(0, 150) }));
  return friends.length;
}

function readRecipients_() {
  const sh = sheet_(SHEET_RECIP);
  const n = sh ? sh.getLastRow() - 1 : 0;
  if (n < 1) return [];
  return sh.getRange(2, 1, n, 5).getValues()
    .filter(r => r[2])
    .map(r => ({ on: r[0] === true || String(r[0]).toUpperCase() === 'TRUE', name: String(r[1]), uuid: String(r[2]), kid: String(r[4] || '') }));
}

function setStatus_(msg) { props_().setProperty('KAKAO_STATUS', now_() + ' · ' + msg); }

// 체크된 사람에게 카톡 보내기 (5명씩 나눠서). 받은 사람 수를 돌려줘요.
function sendToRecipients_(text) {
  const access = senderAccess_();
  syncFriends_(access);
  const current = syncFriends_.current || [];
  const all = readRecipients_();
  const self = selfOn_();
  if (!all.length && !self) throw new Error('아직 알림 받을 사람이 없어요. 받을 가족이 앱 아래쪽 "카톡 알림 받기"를 마쳐야 목록에 나타나요. (받을 사람은 보내는 사람의 카톡 친구이고, 카카오 개발자 앱의 멤버여야 해요. 보내는 사람 본인은 목록에 나오지 않아요.)');
  const checked = all.filter(r => r.on);
  if (!checked.length && !self) throw new Error('알림 받을 사람이 체크되어 있지 않아요. ⚙️ 설정 → 알림 받을 사람에서 이름 옆 칸을 체크해 주세요.');
  // 친구를 끊었거나 앱 연결을 해제한 사람은 보내지 않아요
  const recips = checked.filter(r => current.indexOf(r.uuid) >= 0);
  const gone = checked.filter(r => current.indexOf(r.uuid) < 0).map(r => r.name);
  if (!recips.length && !self) {
    const names = syncFriends_.names || [];
    const same = gone.filter(n => names.indexOf(n) >= 0);
    if (!current.length) throw new Error('카카오가 알려준 친구가 0명이에요. 받을 사람이 이 앱의 \"카톡 알림 받기\"를 마쳐서 친구 목록 제공에 동의해야 보내는 계정에 보여요. (보내는 계정과 받을 사람 모두 카카오 개발자 앱의 멤버여야 해요.)');
    if (same.length) throw new Error(same.join(', ') + '은(는) 이름은 카카오 친구 목록에 있는데 예전에 저장된 식별값과 달라요. ⚙️ 설정의 받을 사람 목록에서 같은 이름이 두 개면 \"지금 카카오 목록에 없음\" 표시가 없는 쪽을 체크해 주세요.');
    throw new Error('카카오가 지금 알려준 친구는 ' + current.length + '명(' + names.slice(0, 8).join(', ') + (names.length > 8 ? ' 외' : '') + ')인데, 체크된 사람(' + gone.join(', ') + ')은 그 안에 없어요. 받을 사람이 앱에서 \"카톡 알림 받기\"를 다시 마쳐야 해요.');
  }
  const url = appUrl_();
  const tpl = { object_type: 'text', text: text.slice(0, 200), link: { web_url: url, mobile_web_url: url }, button_title: '앱 열기' };
  let ok = 0;
  const fails = gone.slice();
  for (let i = 0; i < recips.length; i += 5) {
    const batch = recips.slice(i, i + 5);
    const r = kapi_('post', 'https://kapi.kakao.com/v1/api/talk/friends/message/default/send', access, {
      receiver_uuids: JSON.stringify(batch.map(x => x.uuid)),
      template_object: JSON.stringify(tpl),
    });
    const good = r.successful_receiver_uuids || [];
    ok += good.length;
    batch.filter(x => good.indexOf(x.uuid) < 0).forEach(x => fails.push(x.name));
  }
  if (self) { // 보내는 계정 본인에게는 '나에게 보내기'로 보내요
    try {
      kapi_('post', 'https://kapi.kakao.com/v2/api/talk/memo/default/send', access, { template_object: JSON.stringify(tpl) });
      ok += 1;
    } catch (e) { fails.push('나'); }
  }
  setStatus_(ok + '명에게 보냄' + (fails.length ? ' (실패: ' + fails.join(', ') + ')' : ''));
  return { ok: ok, fails: fails };
}

// ---------------------------------------------------------------- 매일 아침 알림

// 카톡 알림은 냉장·냉동·실온 분류만 보내요. 약품·영양제처럼 유통기한이 지나도 쓸 수 있는 것들은 알림에서 빼요.
const NOTIFY_CATS = ['fridge', 'freezer', 'pantry'];
function notifyRank_(cat) { const i = NOTIFY_CATS.indexOf(cat); return i < 0 ? 9 : i; }
function notifyCatNames_() { return NOTIFY_CATS.map(id => catMap_()[id] || id).join('·'); }

function daysLeft_(expiry, today) {
  const a = expiry.split('-').map(Number), b = today.split('-').map(Number);
  if (a.length !== 3 || a.some(isNaN)) return null;
  return Math.round((Date.UTC(a[0], a[1] - 1, a[2]) - Date.UTC(b[0], b[1] - 1, b[2])) / 86400000);
}
function ddayText_(n) { return n < 0 ? (-n) + '일 지남' : n === 0 ? '오늘까지' : 'D-' + n; }

// 카톡 메시지는 200자까지라 넘치면 뒤쪽을 '외 N개'로 줄여요
function alertText_(list) {
  for (let k = list.length; k >= 1; k--) {
    const shown = list.slice(0, k);
    const over = shown.filter(i => i.d < 0), soon = shown.filter(i => i.d >= 0);
    const lines = ['🔔 우리집 물품관리 알림'];
    if (over.length) lines.push('지남: ' + over.map(i => i.name + '(' + ddayText_(i.d) + ')').join(', '));
    if (soon.length) lines.push('임박: ' + soon.map(i => i.name + '(' + ddayText_(i.d) + ')').join(', '));
    if (k < list.length) lines.push('외 ' + (list.length - k) + '개');
    const text = lines.join('\n');
    if (text.length <= 200) return text;
  }
  return ('🔔 우리집 물품관리 알림\n확인할 물품 ' + list.length + '개').slice(0, 200);
}

// 매일 아침 트리거가 실행합니다. 임박한 물품이 없으면 보내지 않아요.
function dailyAlert() {
  const s = settings_();
  const today = todayStr_();
  const list = readItems_()
    .map(it => Object.assign(it, { d: daysLeft_(it.expiry, today) }))
    .filter(it => it.d !== null && it.d <= s.days && NOTIFY_CATS.indexOf(it.category) >= 0)
    .sort((a, b) => notifyRank_(a.category) - notifyRank_(b.category) || a.d - b.d); // 냉장 → 냉동 → 실온 순
  if (!list.length) { Logger.log('냉장·냉동·실온 중 임박한 물품이 없어 보내지 않았어요.'); return; }
  try {
    const r = sendToRecipients_(alertText_(list));
    Logger.log(r.ok + '명에게 카톡을 보냈어요.' + (r.fails.length ? ' 실패: ' + r.fails.join(', ') : ''));
  } catch (e) {
    setStatus_('보내지 못함: ' + e.message);
    throw e;
  }
}

// 물품 목록의 🔔 알림 버튼: 그 물품 하나를 체크된 사람에게 바로 알려요. 같은 물품은 10분에 한 번만.
const NOTIFY_COOLDOWN_SEC = 600;
function itemAlertText_(it, d, by) {
  const lines = ['🔔 우리집 물품관리 알림',
    it.name + ' · ' + ddayText_(d) + ' (' + it.expiry.replace(/-/g, '.') + '까지)',
    (catMap_()[it.category] || '기타') + ' · 남은 수량 ' + it.qty + (it.unit || '')];
  if (it.memo) lines.push('메모: ' + it.memo);
  if (by) lines.push(by + '님이 보낸 알림이에요.');
  return lines.join('\n').slice(0, 200);
}
function notifyItem_(p) {
  const it = readItems_().filter(x => x.id === String((p && p.id) || ''))[0];
  if (!it) throw new Error('이미 삭제된 물품이에요. 화면을 새로고침해 주세요.');
  if (NOTIFY_CATS.indexOf(it.category) < 0) throw new Error('카톡 알림은 ' + notifyCatNames_() + ' 물품만 보낼 수 있어요. ' + it.name + '은(는) 제외돼요.');
  const days = settings_().days;
  const d = daysLeft_(it.expiry, todayStr_());
  if (d === null) throw new Error(it.name + '은(는) 유통기한이 없어서 알림을 보낼 수 없어요.');
  if (d > days) throw new Error(it.name + '은(는) 유통기한이 ' + days + '일보다 많이 남아서 아직 알림을 보낼 수 없어요.');
  const cache = CacheService.getScriptCache();
  const key = 'nt_' + it.id;
  if (cache.get(key)) throw new Error('방금 ' + it.name + ' 알림을 보냈어요. 10분 뒤에 다시 보낼 수 있어요.');
  cache.put(key, '1', NOTIFY_COOLDOWN_SEC);
  const by = by_(p);
  let r;
  try { r = sendToRecipients_(itemAlertText_(it, d, by)); }
  catch (e) { cache.remove(key); throw e; }
  const note = r.ok + '명에게 카톡' + (r.fails.length ? ', 실패: ' + r.fails.join(', ') : '');
  return Object.assign(withLock_(() => writeLog_('notify', it.name, it.qty, it.unit, note, by)), { sent: r });
}

// 편집기에서 실행하면 체크된 사람에게 테스트 카톡을 바로 보내요.
function testKakao() {
  const r = sendToRecipients_(TEST_TEXT);
  Logger.log(r.ok + '명에게 보냈어요.' + (r.fails.length ? ' 실패: ' + r.fails.join(', ') : ''));
}

// ---------------------------------------------------------------- 카카오 연결용 작은 페이지

function esc_(s) { return String(s).replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c])); }

const PAGE_CSS =
  '<style>:root{--bg:#f3f6f6;--s:#fff;--ink:#15211f;--mu:#5a6966;--line:#d9e2e0;--ac:#0d6e63;--kk:#fee500;--err:#b8322a;color-scheme:light}' +
  '@media (prefers-color-scheme:dark){:root{--bg:#0f1716;--s:#16211f;--ink:#e3ecea;--mu:#93a5a1;--line:#2a3a37;--ac:#4cc2b1;--err:#ff8a7e;color-scheme:dark}}' +
  '*{box-sizing:border-box}body{margin:0;background:var(--bg);color:var(--ink);font-family:"Noto Sans KR",system-ui,"Malgun Gothic",sans-serif;font-size:15px;line-height:1.6}' +
  '.c{max-width:460px;margin:40px auto;padding:0 16px}.card{background:var(--s);border:1px solid var(--line);border-radius:16px;padding:24px;display:flex;flex-direction:column;gap:14px}' +
  'h1{font-size:1.3rem;margin:0}p{margin:0}.mu{color:var(--mu);font-size:.88rem}input{font:inherit;padding:10px 12px;border:1px solid var(--line);border-radius:9px;background:var(--bg);color:var(--ink);width:100%}' +
  'button,.btn{font:inherit;font-weight:700;border:none;border-radius:10px;padding:11px 16px;background:var(--ac);color:#fff;cursor:pointer;text-align:center;text-decoration:none;display:block}' +
  '.kakao{background:var(--kk);color:#191600}.err{color:var(--err);font-size:.88rem}code{background:var(--bg);padding:2px 6px;border-radius:6px;word-break:break-all;user-select:all}a{color:var(--ac)}[hidden]{display:none!important}</style>';

function page_(title, msg) {
  const html = PAGE_CSS + '<div class="c"><div class="card"><h1>' + esc_(title) + '</h1><p>' + esc_(msg) + '</p>' +
    '<a class="btn" href="' + esc_(appUrl_()) + '" target="_top">앱으로 돌아가기</a></div></div>';
  return HtmlService.createHtmlOutput(html).setTitle('우리집 물품관리').addMetaTag('viewport', 'width=device-width, initial-scale=1');
}

function kakaoStartPage_(role) {
  const sender = role === 'sender';
  const html = PAGE_CSS + '<div class="c"><form class="card" id="f">' +
    '<h1>' + (sender ? '카톡 발신 설정' : '카톡 알림 받기') + '</h1>' +
    '<p>' + (sender
      ? '알림을 보낼 가족 한 명의 카카오 계정을 연결해요. 이 계정이 카톡 친구에게 알림을 보내요. 보내는 사람 본인은 알림을 받지 않아요.'
      : '카카오 로그인으로 알림 받기에 동의하면, 보내는 사람과 카톡 친구인 경우 매일 아침 유통기한 알림을 1:1 채팅으로 받아요.') + '</p>' +
    '<input id="pin" type="password" placeholder="가족 비밀번호" autocomplete="off">' +
    '<button type="submit" id="go">다음</button><p class="err" id="err"></p>' +
    '<div id="next" hidden style="display:flex;flex-direction:column;gap:12px">' +
    (sender ? '<p class="mu" id="st"></p><p class="mu">카카오에 등록할 Redirect URI<br><code id="ru"></code></p>' : '') +
    '<a class="btn kakao" id="kk" target="_top">카카오 로그인으로 계속</a></div>' +
    '<a class="mu" href="' + esc_(appUrl_()) + '" target="_top">앱으로 돌아가기</a></form></div>' +
    '<script>document.getElementById("f").addEventListener("submit",function(e){e.preventDefault();var b=document.getElementById("go");b.disabled=true;' +
    'document.getElementById("err").textContent="";google.script.run.withSuccessHandler(function(r){b.hidden=true;document.getElementById("pin").hidden=true;' +
    'document.getElementById("kk").href=r.url;document.getElementById("next").hidden=false;' +
    (sender ? 'document.getElementById("ru").textContent=r.redirect;document.getElementById("st").textContent=(r.connected?"현재 연결됨. 다시 연결하면 보내는 계정이 바뀌어요. ":"아직 연결된 계정이 없어요. ")+(r.status?"최근 상태: "+r.status+". ":"")+"받는 사람: "+(r.recipients.length?r.recipients.join(", "):"아직 없음");' : '') +
    '}).withFailureHandler(function(err){b.disabled=false;var m=String(err&&err.message||err);document.getElementById("err").textContent=/AUTH/.test(m)?"가족 비밀번호가 맞지 않아요.":/LOCKED/.test(m)?"여러 번 틀려서 10분 동안 잠겼어요.":m.replace(/^Error: /,"");})' +
    '.kakaoAuthUrl(document.getElementById("pin").value,"' + role + '");});</script>';
  return HtmlService.createHtmlOutput(html).setTitle('우리집 물품관리 · 카톡 알림').addMetaTag('viewport', 'width=device-width, initial-scale=1');
}

// ===== 코드 끝 · 이 줄 아래에는 아무것도 없어야 해요 =====
