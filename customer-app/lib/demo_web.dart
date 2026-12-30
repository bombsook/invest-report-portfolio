import 'dart:js_interop';

@JS('sessionStorage.getItem')
external String? _read(String name);
String? snapshot() => _read('invest.demo.v3');

@JS('location.replace')
external void _replace(String url);
void home() => _replace('/?roles');
