# Derlenen release APK ve AAB'den reklam paketini cikarir: dex + resources.arsc/res (APK) + resources.pb/res (AAB) + pack.json
import glob, json, os, re, struct, subprocess, sys, zipfile
import xml.etree.ElementTree as ET

PKG = 'com.webaa.adspack'
apks = glob.glob('app/build/outputs/apk/release/*.apk')
aabs = glob.glob('app/build/outputs/bundle/release/*.aab')
if not apks:
    sys.exit('Release APK bulunamadi')
if not aabs:
    sys.exit('Release AAB bulunamadi')
apk, aab = apks[0], aabs[0]

gms = None
for root_dir, _, files in os.walk(os.path.expanduser('~/.gradle/caches')):
    if 'values.xml' in files and root_dir.replace('\\', '/').endswith('res/values'):
        m = re.search(r'name="google_play_services_version">(\d+)<', open(os.path.join(root_dir, 'values.xml'), encoding='utf-8', errors='ignore').read())
        if m:
            gms = int(m.group(1))
            break
if not gms:
    gms = 12451000
    print('Uyari: google_play_services_version bulunamadi, 12451000 kullanildi')
print('google_play_services_version:', gms)

errors = []

def fail(msg):
    # denetim hatalari biriktirilir, hepsi bir seferde yazilir
    errors.append(msg)
    print('HATA:', msg)

def stop_if_errors():
    if errors:
        sys.exit('Paket olusturulamadi (%d hata):\n- %s' % (len(errors), '\n- '.join(errors)))

def aapt_files(dump, name):
    # "aapt2 dump resources" ciktisinda verilen kaynagin dosya yollari: "(nodpi) (file) res/xx.png type=PNG"
    out, inside = [], False
    for line in dump.splitlines():
        t = line.strip()
        m = re.match(r'resource 0x[0-9a-fA-F]{8}\s+(\S+)', t)
        if m:
            inside = m.group(1).split(':')[-1] == name
        elif t.startswith('type '):
            inside = False
        elif inside:
            f = re.search(r'\(file\)\s+(\S+)', t)
            if f:
                out.append(f.group(1))
    return out

def find_aapt2():
    for r in (os.environ.get('ANDROID_HOME'), os.environ.get('ANDROID_SDK_ROOT'), '/usr/local/lib/android/sdk'):
        if r:
            c = sorted(glob.glob(os.path.join(r, 'build-tools', '*', 'aapt2')))
            if c:
                return c[-1]
    return None

with zipfile.ZipFile(apk) as za, zipfile.ZipFile(aab) as zb:
    an, bn = za.namelist(), zb.namelist()
    dex = sorted(n for n in an if re.fullmatch(r'classes\d*\.dex', n))
    if not dex:
        sys.exit('APK icinde dex yok')
    if 'resources.arsc' not in an:
        sys.exit('APK icinde resources.arsc yok')
    if 'base/resources.pb' not in bn:
        sys.exit('AAB icinde base/resources.pb yok')
    dexdata = b''.join(za.read(n) for n in dex)
    if b'Lcom/webaa/adspack/AdsBoot;' not in dexdata:
        fail('dex icinde AdsBoot sinifi yok (R8 silmis olabilir)')
    if b'Lcom/webaa/adspack/BillingBoot;' not in dexdata:
        fail('dex icinde BillingBoot sinifi yok (R8 silmis olabilir)')
    if b'Lcom/android/billingclient/api/BillingClient;' not in dexdata:
        fail('dex icinde Google Play Billing kutuphanesi yok')
    if b'Lcom/webaa/pushpack/PushBoot;' not in dexdata:
        fail('dex icinde PushBoot sinifi yok (R8 silmis olabilir)')
    if b'Lcom/google/firebase/messaging/FirebaseMessaging;' not in dexdata:
        fail('dex icinde Firebase Messaging kutuphanesi yok')
    if b'Lcom/webaa/extpack/ExtBoot;' not in dexdata:
        fail('dex icinde ExtBoot sinifi yok (R8 silmis olabilir)')
    if b'Lcom/webaa/extpack/BioBridge;' not in dexdata:
        fail('dex icinde BioBridge sinifi yok (R8 silmis olabilir)')
    for cls in ('BgService', 'OpenActivity', 'Links', 'Iam', 'Fb', 'SpaClient', 'SpaPath', 'Seg', 'Upd'):
        if ('Lcom/webaa/extpack/%s;' % cls).encode() not in dexdata:
            fail('dex icinde %s sinifi yok (R8 silmis olabilir)' % cls)
    for cls in ('com/google/firebase/analytics/FirebaseAnalytics', 'com/google/firebase/inappmessaging/FirebaseInAppMessaging', 'com/google/firebase/inappmessaging/display/FirebaseInAppMessagingDisplay'):
        if ('L%s;' % cls).encode() not in dexdata:
            fail('dex icinde %s yok' % cls)
    for ph in (b'WEBAA_GOOGLE_APP_ID', b'WEBAA_SENDER_ID', b'WEBAA_API_KEY', b'WEBAA_PROJECT_ID'):
        ar = za.read('resources.arsc')
        if (ph not in ar and ph.decode().encode('utf-16-le') not in ar) or ph not in zb.read('base/resources.pb'):
            fail('kaynak tablosunda yer tutucu yok: %s' % ph.decode())
    if 'base/res/xml/webaa_nsc.xml' not in bn:
        fail('AAB icinde res/xml/webaa_nsc.xml yok')
    # AAB'de kaynak adlari korunur; APK'da kisaltilir (res/Ko.png gibi), yol aapt2'den okunur.
    # Kutuphaneler (or. AppCompat) cok sayida ayni boyutta PNG getirdigi icin boyuta gore arama YAPILMAZ.
    ib = [n[5:] for n in bn if re.fullmatch(r'base/res/mipmap[^/]*/ic_launcher\.png', n)]
    if len(ib) != 1:
        fail('AAB icinde tek bir mipmap/ic_launcher.png beklenirken: %s' % ib)

    ia = []
    icon_id = None
    aapt2 = find_aapt2()
    if aapt2:
        out = subprocess.run([aapt2, 'dump', 'resources', apk], capture_output=True, text=True).stdout
        m = re.search(r'resource (0x7f[0-9a-fA-F]{6})\s+mipmap/ic_launcher', out)
        if not m:
            print(out[:1500])
            fail('aapt2 ciktisinda mipmap/ic_launcher bulunamadi')
        else:
            icon_id = int(m.group(1), 16)
            print('simge kimligi:', m.group(1))
        mn = re.search(r'resource (0x7f[0-9a-fA-F]{6})\s+xml/webaa_nsc\b', out)
        if not mn:
            print(out[:1500])
            fail('aapt2 ciktisinda xml/webaa_nsc bulunamadi')
        else:
            print('ag guvenlik ayari kimligi:', mn.group(1))
        nsc_id = int(mn.group(1), 16) if mn else None
        ia = [n for n in aapt_files(out, 'mipmap/ic_launcher') if n in an]
        if len(ia) == 1:
            print('aapt2 simge yolu:', ia[0])
        elif len(ib) == 1:
            # yedek yontem: AAB'deki simgeyle birebir ayni icerik
            want = zb.read('base/' + ib[0])
            ia = [n for n in an if n.startswith('res/') and n.endswith('.png') and za.read(n) == want]
            print('Uyari: aapt2 ciktisindan simge yolu okunamadi, icerikle arandi:', ia)
        if len(ia) != 1:
            i = out.find('mipmap/ic_launcher')
            print(out[max(0, i - 200):i + 600])
            fail('APK icinde simge dosyasi belirlenemedi: %s' % ia)
    else:
        sys.exit('aapt2 bulunamadi, simge kimligi okunamadi')

    cands = glob.glob('app/build/intermediates/merged_manifest*/release/**/AndroidManifest.xml', recursive=True)
    bacts = []
    for mf in cands[:1]:
        txt = open(mf, encoding='utf-8').read()
        names = re.findall(r'<(?:activity|service|provider|receiver)[^>]*android:name="([^"]+)"', txt)
        print('Birlesik manifest bilesenleri:', names)
        for tag in re.findall(r'<activity\b[^>]*>', txt):
            m = re.search(r'android:name="(com\.android\.billingclient\.[^"]+)"', tag)
            if not m:
                continue
            cc = re.search(r'android:configChanges="([^"]*)"', tag)
            th = re.search(r'android:theme="([^"]*)"', tag)
            bacts.append({'name': m.group(1), 'configChanges': cc.group(1) if cc else '', 'theme': th.group(1) if th else ''})
    print('Billing etkinlikleri:', bacts)
    if not bacts:
        print('Uyari: birlesik manifestte billing etkinligi bulunamadi, Webaa varsayilan ProxyBillingActivity satirini kullanir')
    # Firebase push: birlesik manifestten yalnizca push bilesenleri (reklam ve billing kendi satirlarini Webaa'da ekler)
    AN = '{http://schemas.android.com/apk/res/android}'
    pm = next((p for p in cands if 'FirebaseInitProvider' in open(p, encoding='utf-8').read()), None)
    if not pm:
        print('Aday manifestler:', cands)
        fail('Birlesik manifestte Firebase bilesenleri bulunamadi')
        stop_if_errors()
    unresolved = []

    def fixv(tag, key, v):
        if key == 'android:authorities' or (tag in ('permission', 'uses-permission') and key == 'android:name'):
            v = v.replace(PKG, '{PKG}')
        if v == '@integer/google_play_services_version' and gms:
            return str(gms)
        if v.startswith('@'):
            unresolved.append((tag, key, v))
        return v

    def conv(e):
        attrs = {}
        for k, v in e.attrib.items():
            if k.startswith(AN):
                key = 'android:' + k[len(AN):]
            elif k.startswith('{'):
                continue
            else:
                key = k
            attrs[key] = fixv(e.tag, key, v)
        return {'tag': e.tag, 'attrs': attrs, 'children': [conv(c) for c in e]}

    def nm(e):
        return e.attrib.get(AN + 'name', '')

    OKP = ('com.google.firebase.', 'com.webaa.pushpack.', 'com.google.android.datatransport.')
    PERMS = ('android.permission.INTERNET', 'android.permission.ACCESS_NETWORK_STATE', 'android.permission.WAKE_LOCK', 'android.permission.POST_NOTIFICATIONS')

    def keep_app(e):
        n = nm(e)
        return n.startswith(OKP) or n == 'com.google.android.gms.common.api.GoogleApiActivity' or (e.tag == 'meta-data' and n == 'com.google.android.gms.version')

    def keep_top(e):
        if e.tag not in ('uses-permission', 'permission'):
            return False
        n = nm(e)
        return n in PERMS or 'c2dm' in n or n.startswith(PKG + '.')

    proot = ET.parse(pm).getroot()
    papp = proot.find('application')
    push = {'top': [conv(c) for c in proot if keep_top(c)], 'app': [conv(c) for c in papp if keep_app(c)] if papp is not None else []}

    # Analytics + uygulama ici mesaj ayri listeye alinir: yalnizca anahtari acik uygulamanin manifestine eklenir
    def is_fa(n):
        return any(k in n for k in ('com.google.firebase.analytics.', 'com.google.firebase.inappmessaging.', 'com.google.firebase.abt.'))

    registrars = []
    for e in push['app']:
        if e['tag'] == 'service' and e['attrs'].get('android:name') == 'com.google.firebase.components.ComponentDiscoveryService':
            registrars += [c for c in e['children'] if is_fa(c['attrs'].get('android:name', ''))]
            e['children'] = [c for c in e['children'] if not is_fa(c['attrs'].get('android:name', ''))]
    push['app'] = [e for e in push['app'] if not is_fa(e['attrs'].get('android:name', ''))]
    FA_PERMS = PERMS + ('com.google.android.gms.permission.AD_ID', 'android.permission.ACCESS_ADSERVICES_ATTRIBUTION', 'android.permission.ACCESS_ADSERVICES_AD_ID',
                        'com.google.android.finsky.permission.BIND_GET_INSTALL_REFERRER_SERVICE')
    have = [t['attrs'].get('android:name') for t in push['top']]
    fa_top = [conv(c) for c in proot if c.tag == 'uses-permission' and nm(c) in FA_PERMS and nm(c) not in have]
    fa_app = [conv(c) for c in papp if nm(c).startswith('com.google.android.gms.measurement.')]
    analytics = {'registrars': registrars, 'top': fa_top, 'app': fa_app}
    print('Analytics kayitcilari:', [r['attrs'].get('android:name') for r in registrars])
    print('Analytics bilesenleri:', [t['attrs'].get('android:name') for t in fa_app], '| izinler:', [t['attrs'].get('android:name') for t in fa_top])
    if not any('inappmessaging' in r['attrs'].get('android:name', '') for r in registrars) or not fa_app:
        fail('Analytics / uygulama ici mesaj bilesenleri birlesik manifestte bulunamadi')
    print('Push izinleri:', [t['attrs'].get('android:name') for t in push['top']])
    print('Push bilesenleri:', [t['attrs'].get('android:name') for t in push['app']])
    print('Cozulmeyen kaynak referanslari:', unresolved)
    if not any((t['attrs'].get('android:name') or '').endswith('PushService') for t in push['app']):
        fail('Push bileseni (PushService) birlesik manifestte yok')
    stop_if_errors()
    os.makedirs('dist', exist_ok=True)
    out = 'dist/ads-pack.zip'
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as zo:
        for n in dex:
            zo.writestr(n, za.read(n))
        zo.writestr('apk/resources.arsc', za.read('resources.arsc'))
        for n in an:
            if n.startswith('res/') and not n.endswith('/'):
                zo.writestr('apk/' + n, za.read(n))
        zo.writestr('aab/resources.pb', zb.read('base/resources.pb'))
        for n in bn:
            if n.startswith('base/res/') and not n.endswith('/'):
                zo.writestr('aab/' + n[5:], zb.read(n))
        zo.writestr('pack.json', json.dumps({'version': 10, 'api': 10, 'ext': 6, 'analytics': analytics, 'nscId': nsc_id, 'init': 'ads', 'billing': True, 'push': push, 'package': PKG, 'gmsVersion': gms, 'iconId': icon_id, 'iconApk': ia[0], 'iconAab': ib[0], 'billingActs': bacts}, indent=1))
print('Paket:', out, os.path.getsize(out), 'bayt; dex:', dex)
