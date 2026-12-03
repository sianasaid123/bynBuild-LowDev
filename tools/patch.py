import re, pathlib

m = pathlib.Path('android/app/src/main/AndroidManifest.xml')
t = m.read_text(encoding='utf-8')
perms = '''    <uses-permission android:name="android.permission.INTERNET"/>
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE"/>
    <uses-permission android:name="android.permission.ACCESS_WIFI_STATE"/>
    <uses-permission android:name="android.permission.CHANGE_WIFI_STATE"/>
    <uses-permission android:name="android.permission.ACCESS_FINE_LOCATION"/>
    <uses-permission android:name="android.permission.NEARBY_WIFI_DEVICES" android:usesPermissionFlags="neverForLocation"/>
    <uses-permission android:name="android.permission.POST_NOTIFICATIONS"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE"/>
    <uses-permission android:name="android.permission.FOREGROUND_SERVICE_CONNECTED_DEVICE"/>
    <uses-permission android:name="android.permission.WAKE_LOCK"/>
'''
t = t.replace('<application', perms + '    <application', 1)
svc = '<service android:name=".ProxyService" android:exported="false" android:foregroundServiceType="connectedDevice"/>'
t = t.replace('</application>', '    ' + svc + '\n    </application>', 1)
t = re.sub(r'android:label="[^"]*"', 'android:label="مشاركة النت"', t, count=1)
m.write_text(t, encoding='utf-8')

for f in ('android/app/build.gradle', 'android/app/build.gradle.kts'):
    p = pathlib.Path(f)
    if p.exists():
        p.write_text(p.read_text(encoding='utf-8').replace('flutter.minSdkVersion', '26'), encoding='utf-8')
