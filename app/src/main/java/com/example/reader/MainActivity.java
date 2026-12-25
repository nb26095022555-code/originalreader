package com.example.reader;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.webkit.*;
import android.widget.Toast;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONObject;
import org.w3c.dom.*;
import javax.xml.parsers.DocumentBuilderFactory;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
  private WebView web;
  private final ArrayList<String> chapters = new ArrayList<>();
  private String bookName = "";
  private int currentChapter = 0;
  private static final int PICK_BOOK = 92;
  private final Handler main = new Handler(Looper.getMainLooper());

  @Override public void onCreate(Bundle state) {
    super.onCreate(state);
    web = new WebView(this); setContentView(web);
    WebSettings s = web.getSettings(); s.setJavaScriptEnabled(true); s.setDomStorageEnabled(true);
    s.setAllowFileAccess(true); s.setAllowContentAccess(true);
    web.setWebViewClient(new WebViewClient());
    web.addJavascriptInterface(new Object() {
      @JavascriptInterface public void chooseBook() { main.post(() -> openBook()); }
      @JavascriptInterface public void nextChapter() { main.post(() -> displayChapter(currentChapter + 1)); }
      @JavascriptInterface public void previousChapter() { main.post(() -> displayChapter(currentChapter - 1)); }
    }, "NativeReader");
    web.loadUrl("file:///android_asset/index.html");
  }
  private void openBook() {
    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
    i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*");
    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[]{"text/plain", "application/epub+zip", "application/octet-stream"});
    startActivityForResult(i, PICK_BOOK);
  }
  @Override protected void onActivityResult(int req, int result, Intent data) {
    super.onActivityResult(req, result, data);
    if(req != PICK_BOOK || result != RESULT_OK || data == null || data.getData() == null) return;
    Uri uri = data.getData();
    String name = "book";
    try (android.database.Cursor c = getContentResolver().query(uri, null, null, null, null)) {
      if(c != null && c.moveToFirst()) { int n = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME); if(n >= 0) name = c.getString(n); }
    } catch(Exception ignored) {}
    final String selectedName = name;
    Toast.makeText(this, "正在导入…", Toast.LENGTH_SHORT).show();
    new Thread(() -> {
      try {
        ArrayList<String> resultChapters;
        if(selectedName.toLowerCase(Locale.ROOT).endsWith(".epub")) resultChapters = readEpub(uri);
        else resultChapters = splitText(readString(getContentResolver().openInputStream(uri)));
        if(resultChapters.isEmpty()) throw new IOException("书籍没有可读取的正文");
        main.post(() -> {chapters.clear(); chapters.addAll(resultChapters); bookName = selectedName; displayChapter(0);});
      } catch(Exception e) { main.post(() -> Toast.makeText(this, "导入失败：" + e.getMessage(), Toast.LENGTH_LONG).show()); }
    }).start();
  }
  private static String readString(InputStream in) throws IOException {
    if(in == null) throw new IOException("无法打开文件");
    try(InputStream source=in; ByteArrayOutputStream out=new ByteArrayOutputStream()) {
      byte[] buffer = new byte[8192]; int n;
      while((n=source.read(buffer))!=-1) out.write(buffer,0,n);
      return out.toString("UTF-8");
    }
  }
  private static ArrayList<String> splitText(String t) {
    ArrayList<String> out = new ArrayList<>();
    // Keep each WebView rendering batch bounded. Split at paragraph boundaries when possible.
    int start=0;
    while(start<t.length()) {
      int end=Math.min(start+14000,t.length());
      if(end<t.length()) { int p=t.lastIndexOf('\n',end); if(p>start+7000) end=p+1; }
      out.add(t.substring(start,end)); start=end;
    }
    return out;
  }
  private static Document xml(byte[] bytes) throws Exception {
    DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();
    f.setNamespaceAware(true);
    try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true); } catch (javax.xml.parsers.ParserConfigurationException ignored) { }
    try { f.setFeature("http://xml.org/sax/features/external-general-entities", false); } catch (javax.xml.parsers.ParserConfigurationException ignored) { }
    try { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false); } catch (javax.xml.parsers.ParserConfigurationException ignored) { }
    return f.newDocumentBuilder().parse(new ByteArrayInputStream(bytes));
  }
  private static byte[] zipEntry(ZipFile zip,String path) throws Exception {
    ZipEntry e=zip.getEntry(path); if(e==null) throw new IOException("EPUB 文件缺失："+path);
    try(InputStream in=zip.getInputStream(e); ByteArrayOutputStream out=new ByteArrayOutputStream()) {
      byte[] b=new byte[8192]; int n; while((n=in.read(b))!=-1)out.write(b,0,n);return out.toByteArray();
    }
  }
  private ArrayList<String> readEpub(Uri uri) throws Exception {
    File tmp=File.createTempFile("reader-", ".epub", getCacheDir());
    try {
      try(InputStream in=getContentResolver().openInputStream(uri); OutputStream out=new FileOutputStream(tmp)) {
        if(in==null)throw new IOException("无法读取 EPUB");byte[] b=new byte[8192];int n;while((n=in.read(b))!=-1)out.write(b,0,n);
      }
      try(ZipFile zip=new ZipFile(tmp)) {
        Document container=xml(zipEntry(zip,"META-INF/container.xml"));
        String opf= ((Element)container.getElementsByTagNameNS("*","rootfile").item(0)).getAttribute("full-path");
        Document packageDoc=xml(zipEntry(zip,opf));
        Map<String,String> manifest=new HashMap<>();
        NodeList items=packageDoc.getElementsByTagNameNS("*","item");
        for(int i=0;i<items.getLength();i++) {Element el=(Element)items.item(i);manifest.put(el.getAttribute("id"),el.getAttribute("href"));}
        String base=opf.contains("/")?opf.substring(0,opf.lastIndexOf('/')+1):"";
        ArrayList<String> out=new ArrayList<>();
        NodeList spine=packageDoc.getElementsByTagNameNS("*","itemref");
        for(int i=0;i<spine.getLength();i++) {
          Element el=(Element)spine.item(i);String href=manifest.get(el.getAttribute("idref"));if(href==null)continue;
          String path=new java.net.URI(null,null,"/"+base+href,null).normalize().getPath().substring(1);
          ZipEntry entry=zip.getEntry(path);if(entry==null)continue;
          String html=new String(zipEntry(zip,path),StandardCharsets.UTF_8);
          html=html.replaceAll("(?is)<(script|style|nav)\\b[^>]*>.*?</\\1>"," ");
          html=html.replaceAll("(?i)</(p|div|h[1-6]|li|section|blockquote|br)>|<br\\s*/?>","\n\n");
          html=html.replaceAll("(?s)<[^>]*>"," ");
          html=html.replace("&nbsp;"," ").replace("&amp;","&").replace("&lt;","<").replace("&gt;",">").replace("&quot;","\"");
          if(!html.trim().isEmpty())out.addAll(splitText(html.trim()));
        }
        return out;
      }
    } finally { tmp.delete(); }
  }
  private void displayChapter(int index) {
    if(index<0||index>=chapters.size())return;
    currentChapter=index;
    String js="window.nativeLoadChapter("+JSONObject.quote(chapters.get(index))+","+JSONObject.quote(bookName)+","+index+","+chapters.size()+")";
    web.evaluateJavascript(js,null);
  }
  @Override public void onBackPressed() {if(web.canGoBack())web.goBack();else super.onBackPressed();}
}
