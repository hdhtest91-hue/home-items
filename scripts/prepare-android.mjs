// 자동 빌드 때 실행돼요. 새로 만들어진 안드로이드 프로젝트에 이 앱에 필요한 설정을 넣어요.
//  1) 사진 찍기(카메라) 권한
//  2) 매번 같은 서명으로 앱을 만드는 설정 + 버전 번호 (설치된 앱 위에 덮어 설치하려면 서명이 같아야 해요)
import fs from 'node:fs';
import path from 'node:path';

const root = process.cwd();
const app = path.join(root, 'android', 'app');
const build = String(process.env.BUILD_NUMBER || '1');
if (!/^\d+$/.test(build)) throw new Error('BUILD_NUMBER는 숫자여야 해요: ' + build);
const read = f => fs.readFileSync(f, 'utf8');
function must(text, needle, what) { if (!text.includes(needle)) throw new Error(what + ' 모양이 예상과 달라요. 이 파일 내용을 알려 주세요.'); }

// 1) 매니페스트: 카메라 권한
const manifestPath = path.join(app, 'src', 'main', 'AndroidManifest.xml');
let manifest = read(manifestPath);
const open = '<manifest xmlns:android="http://schemas.android.com/apk/res/android">';
must(manifest, open, 'AndroidManifest.xml');
if (!manifest.includes('android.permission.CAMERA')) {
  manifest = manifest.replace(open, open + `

    <!-- 사진 찍기 -->
    <uses-permission android:name="android.permission.CAMERA" />
    <uses-feature android:name="android.hardware.camera" android:required="false" />
`);
  fs.writeFileSync(manifestPath, manifest);
}

// 2) 서명 + 버전 번호
const gradlePath = path.join(app, 'build.gradle');
let gradle = read(gradlePath);
if (!gradle.includes('signingConfigs')) {
  const anchor = '    compileSdk = rootProject.ext.compileSdkVersion\n';
  must(gradle, anchor, 'app/build.gradle');
  gradle = gradle.replace(anchor, anchor + `    // 업데이트할 때마다 같은 서명으로 만들어서, 이미 설치한 앱 위에 그대로 덮어 설치할 수 있게 해요 (가족용 설치 파일이라 이렇게 해요)
    signingConfigs {
        debug {
            storeFile file('homeitems.keystore')
            storePassword 'android'
            keyAlias 'androiddebugkey'
            keyPassword 'android'
        }
    }
`);
}
if (!/versionCode \d+/.test(gradle) || !/versionName "[^"]*"/.test(gradle)) throw new Error('버전 정보를 찾지 못했어요. app/build.gradle 내용을 알려 주세요.');
gradle = gradle.replace(/versionCode \d+/, 'versionCode ' + build).replace(/versionName "[^"]*"/, 'versionName "1.' + build + '"');
fs.writeFileSync(gradlePath, gradle);
fs.copyFileSync(path.join(root, 'signing', 'homeitems.keystore'), path.join(app, 'homeitems.keystore'));
console.log('안드로이드 설정 완료 (빌드 번호 ' + build + ')');
