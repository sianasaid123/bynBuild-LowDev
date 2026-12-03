import 'dart:async';
import 'dart:io';
import 'package:flutter/material.dart';
import 'package:flutter/services.dart';

const ch = MethodChannel('netshare');

void main() => runApp(const App());

class App extends StatelessWidget {
  const App({super.key});
  @override
  Widget build(BuildContext context) => MaterialApp(
        title: 'مشاركة النت',
        debugShowCheckedModeBanner: false,
        theme: ThemeData(useMaterial3: true, colorSchemeSeed: const Color(0xFF0E7C86)),
        darkTheme: ThemeData(
            useMaterial3: true,
            colorSchemeSeed: const Color(0xFF0E7C86),
            brightness: Brightness.dark),
        builder: (c, w) => Directionality(textDirection: TextDirection.rtl, child: w!),
        home: const Home(),
      );
}

class Home extends StatefulWidget {
  const Home({super.key});
  @override
  State<Home> createState() => _HomeState();
}

class _HomeState extends State<Home> {
  Map<String, dynamic> s = {};
  bool busy = false, online = true, checking = false;
  String? err;
  Timer? timer;
  int tick = 0;

  bool get running => s['running'] == true;

  @override
  void initState() {
    super.initState();
    poll();
    timer = Timer.periodic(const Duration(seconds: 1), (_) => poll());
  }

  @override
  void dispose() {
    timer?.cancel();
    super.dispose();
  }

  Future<void> poll() async {
    try {
      final r = await ch.invokeMapMethod<String, dynamic>('status');
      if (mounted) setState(() => s = r ?? {});
    } catch (_) {}
    if (tick++ % 5 == 0) checkNet();
  }

  Future<void> checkNet() async {
    if (checking) return;
    checking = true;
    bool ok;
    try {
      final r = await InternetAddress.lookup('example.com').timeout(const Duration(seconds: 4));
      ok = r.isNotEmpty;
    } catch (_) {
      ok = false;
    }
    checking = false;
    if (mounted && ok != online) setState(() => online = ok);
  }

  Future<void> toggle() async {
    setState(() {
      busy = true;
      err = null;
    });
    try {
      await ch.invokeMethod(running ? 'stop' : 'start');
    } on PlatformException catch (e) {
      err = e.message ?? 'حدث خطأ';
    } catch (_) {
      err = 'حدث خطأ غير متوقع';
    }
    await poll();
    if (mounted) setState(() => busy = false);
  }

  Future<void> openTether() async {
    final ok = await ch.invokeMethod('openTether');
    if (ok != true && mounted) setState(() => err = 'تعذر فتح الإعدادات');
  }

  void copy(String v) {
    Clipboard.setData(ClipboardData(text: v));
    ScaffoldMessenger.of(context).showSnackBar(
        const SnackBar(content: Text('تم النسخ'), duration: Duration(seconds: 1)));
  }

  String fmt(num b) {
    if (b < 1024) return '${b.toInt()} B';
    if (b < 1048576) return '${(b / 1024).toStringAsFixed(1)} KB';
    if (b < 1073741824) return '${(b / 1048576).toStringAsFixed(1)} MB';
    return '${(b / 1073741824).toStringAsFixed(2)} GB';
  }

  Widget row(String k, String v) => Padding(
        padding: const EdgeInsets.symmetric(vertical: 2),
        child: Row(children: [
          Text('$k: ', style: const TextStyle(fontWeight: FontWeight.w600)),
          Expanded(child: Text(v, textDirection: TextDirection.ltr, textAlign: TextAlign.start)),
          IconButton(icon: const Icon(Icons.copy, size: 18), onPressed: v.isEmpty ? null : () => copy(v)),
        ]),
      );

  Widget note(IconData i, String t, Color c) => Card(
        color: c,
        child: Padding(
          padding: const EdgeInsets.all(12),
          child: Row(children: [Icon(i), const SizedBox(width: 10), Expanded(child: Text(t))]),
        ),
      );

  @override
  Widget build(BuildContext context) {
    final cs = Theme.of(context).colorScheme;
    final ips = ((s['ips'] as List?) ?? []).cast<String>();
    final serverErr = (s['error'] as String?) ?? '';
    return Scaffold(
      appBar: AppBar(title: const Text('مشاركة النت'), centerTitle: true),
      body: ListView(padding: const EdgeInsets.all(16), children: [
        Card(
          child: Padding(
            padding: const EdgeInsets.all(20),
            child: Column(children: [
              Icon(running ? Icons.wifi_tethering : Icons.wifi_tethering_off,
                  size: 72, color: running ? cs.primary : cs.outline),
              const SizedBox(height: 8),
              Text(running ? 'المشاركة تعمل' : 'المشاركة متوقفة',
                  style: Theme.of(context).textTheme.titleLarge),
              const SizedBox(height: 16),
              SizedBox(
                width: double.infinity,
                child: FilledButton.icon(
                  onPressed: busy ? null : toggle,
                  icon: busy
                      ? const SizedBox(width: 18, height: 18, child: CircularProgressIndicator(strokeWidth: 2))
                      : Icon(running ? Icons.stop : Icons.play_arrow),
                  label: Text(running ? 'إيقاف المشاركة' : 'بدء المشاركة'),
                ),
              ),
            ]),
          ),
        ),
        if (err != null) note(Icons.error_outline, err!, cs.errorContainer),
        if (serverErr.isNotEmpty) note(Icons.error_outline, serverErr, cs.errorContainer),
        if (!online)
          note(Icons.signal_wifi_connected_no_internet_4,
              'لا يوجد اتصال بالإنترنت في هذا الجهاز، فلن تعمل المشاركة.', cs.tertiaryContainer),
        if (running)
          Card(
            child: Padding(
              padding: const EdgeInsets.all(16),
              child: Column(crossAxisAlignment: CrossAxisAlignment.start, children: [
                Text('١) على الجهاز الآخر اتصل بهذه الشبكة',
                    style: Theme.of(context).textTheme.titleMedium),
                row('الشبكة', (s['ssid'] as String?) ?? ''),
                row('كلمة المرور', (s['password'] as String?) ?? ''),
                const Divider(height: 24),
                Text('٢) في إعدادات تلك الشبكة: الوكيل (Proxy) ← يدوي',
                    style: Theme.of(context).textTheme.titleMedium),
                if (ips.isEmpty) const Text('جارٍ تحديد العنوان...'),
                for (final ip in ips) row('العنوان', ip),
                row('المنفذ', '${s['port'] ?? 8080}'),
                const Divider(height: 24),
                Text('الاتصالات النشطة: ${s['active'] ?? 0}   •   البيانات: ${fmt((s['bytes'] as num?) ?? 0)}'),
              ]),
            ),
          ),
        const SizedBox(height: 8),
        OutlinedButton.icon(
          onPressed: openTether,
          icon: const Icon(Icons.settings),
          label: const Text('فتح إعدادات نقطة الاتصال العادية'),
        ),
        const SizedBox(height: 12),
        Text(
          'تستخدم المشاركة إنترنت هذا الجهاز (بيانات الهاتف أو الواي فاي). أندرويد لا يسمح للتطبيقات بتشغيل الهوتسبوت العادي، لذلك ينشئ التطبيق شبكة محلية مع وسيط HTTP/HTTPS. إن كان العنوان الظاهر أكثر من واحد فجرّب الذي يبدأ بـ 192.168 أو 10.',
          style: Theme.of(context).textTheme.bodySmall,
        ),
      ]),
    );
  }
}
