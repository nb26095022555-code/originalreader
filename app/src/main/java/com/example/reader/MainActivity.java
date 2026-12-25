package com.example.reader;

import android.app.Activity;
import android.os.Bundle;
import android.content.Intent;
import android.net.Uri;
import android.provider.OpenableColumns;
import android.database.Cursor;
import android.webkit.*;
import android.widget.Toast;
import android.os.Handler;
import android.os.Looper;
import org.json.*;
import org.w3c.dom.*;
import javax.xml.parsers.*;
import org.xml.sax.InputSource;
import java.io.*;
import java.util.*;
import java.util.zip.*;
import java.nio.charset.StandardCharsets;

public class MainActivity extends Activity {
  private WebView web;
  private final Handler ui=new Handler(Looper.getMainLooper());
  private static final int PICK=9;
  private File library;
  private String currentId="";
  private int currentChapter=0;
  private final ArrayList<String> chapterFiles=new ArrayList<>();
  private final ArrayList<String> chapterNames=new ArrayList<>();
  @Override public void onCreate(Bundle b){super.onCreate(b);library=new File(getFilesDir(),"library");library.mkdirs();
    web=new WebView(this);setContentView(web);WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(true);s.setAllowContentAccess(true);
    web.setWebViewClient(new WebViewClient());web.addJavascriptInterface(new Bridge(),"NativeReader");web.loadUrl("file:///android_asset/index.html");
  }
  private void js(String name,Object... args){JSONArray a=new JSONArray();for(Object v:args)a.put(v);ui.post(()->web.evaluateJavascript("window."+name+".apply(null,"+a.toString()+")",null));}
  class Bridge {
    @JavascriptInterface public void chooseBook(){ui.post(()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/epub+zip","text/plain","application/octet-stream"});startActivityForResult(i,PICK);});}
    @JavascriptInterface public void listBooks(){new Thread(()->{try{JSONArray books=new JSONArray();File[] dirs=library.listFiles();if(dirs!=null)for(File d:dirs){File meta=new File(d,"meta.json");if(meta.isFile()){JSONObject j=new JSONObject(read(meta));j.put("id",d.getName());books.put(j);}}js("receiveBooks",books);}catch(Exception e){js("showError",e.getMessage());}}).start();}
    @JavascriptInterface public void openBook(String id){new Thread(()->{try{File d=safeBook(id);JSONObject meta=new JSONObject(read(new File(d,"meta.json")));JSONArray names=meta.getJSONArray("chapters");chapterFiles.clear();chapterNames.clear();for(int i=0;i<names.length();i++){chapterFiles.add("chapter-"+i+".txt");chapterNames.add(names.getString(i));}currentId=id;int index=Math.max(0,Math.min(meta.optInt("chapter",0),chapterFiles.size()-1));ui.post(()->loadChapter(index));}catch(Exception e){js("showError",e.getMessage());}}).start();}
    @JavascriptInterface public void goChapter(int n){ui.post(()->loadChapter(n));}
    @JavascriptInterface public void savePosition(int chapter,int offset){if(currentId.isEmpty())return;String id=currentId;new Thread(()->{try{File f=new File(safeBook(id),"meta.json");JSONObject j=new JSONObject(read(f));j.put("chapter",chapter);j.put("offset",offset);j.put("lastRead",System.currentTimeMillis());write(f,j.toString());}catch(Exception ignored){}}).start();}
    @JavascriptInterface public void deleteBook(String id){new Thread(()->{try{deleteRecursive(safeBook(id));js("libraryChanged");}catch(Exception e){js("showError",e.getMessage());}}).start();}
  }
  private File safeBook(String id)throws IOException{if(!id.matches("[a-zA-Z0-9_-]+"))throw new IOException("无效图书编号");return new File(library,id);}
  private void loadChapter(int n){if(n<0||n>=chapterFiles.size())return;currentChapter=n;final String id=currentId;new Thread(()->{try{File dir=safeBook(id);JSONObject meta=new JSONObject(read(new File(dir,"meta.json")));String body=read(new File(dir,"chapter-"+n+".txt"));int offset=n==meta.optInt("chapter",0)?meta.optInt("offset",0):0;js("receiveChapter",meta.optString("title"),n,chapterFiles.size(),body,new JSONArray(chapterNames),offset);}catch(Exception e){js("showError",e.getMessage());}}).start();}
  @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(req!=PICK||result!=RESULT_OK||data==null||data.getData()==null)return;Uri uri=data.getData();String name="book";try(Cursor c=getContentResolver().query(uri,null,null,null,null)){if(c!=null&&c.moveToFirst()){int col=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(col>=0)name=c.getString(col);}}catch(Exception ignored){}final String title=name;js("importStarted");new Thread(()->{File dest=null;try{String id=UUID.randomUUID().toString().replace("-","");dest=safeBook(id);dest.mkdirs();ArrayList<String> bodies=new ArrayList<>(),names=new ArrayList<>();if(title.toLowerCase(Locale.ROOT).endsWith(".epub"))parseEpub(uri,bodies,names);else parseTxt(uri,bodies,names);if(bodies.isEmpty())throw new IOException("没有找到可读取的正文");for(int i=0;i<bodies.size();i++)write(new File(dest,"chapter-"+i+".txt"),bodies.get(i));JSONObject meta=new JSONObject();meta.put("title",title.replaceAll("(?i)\\.(epub|txt)$",""));meta.put("chapters",new JSONArray(names));meta.put("chapter",0);meta.put("offset",0);meta.put("lastRead",System.currentTimeMillis());write(new File(dest,"meta.json"),meta.toString());js("importFinished",id);}catch(Exception e){if(dest!=null)deleteRecursive(dest);js("showError","导入失败："+e.getMessage());}}).start();}
  private void parseTxt(Uri uri,ArrayList<String> bodies,ArrayList<String> names)throws Exception{String txt;try(InputStream in=getContentResolver().openInputStream(uri)){txt=readStream(in);}String[] lines=txt.replace("\r\n","\n").split("\n",-1);StringBuilder part=new StringBuilder();String name="正文";for(String line:lines){boolean heading=line.trim().matches("(?i)^(chapter\\s+([0-9ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten)\\b.*|第[一二三四五六七八九十百千万零0-9]+[章节回卷].*)$");if(heading&&part.length()>0){addPart(part.toString(),name,bodies,names);part.setLength(0);name=line.trim();}part.append(line).append('\n');if(part.length()>25000){addPart(part.toString(),name,bodies,names);part.setLength(0);name=name+"（续）";}}addPart(part.toString(),name,bodies,names);}
  private void parseEpub(Uri uri,ArrayList<String> bodies,ArrayList<String> names)throws Exception{File tmp=File.createTempFile("epub-",".zip",getCacheDir());try{try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){if(in==null)throw new IOException("无法打开文件");copy(in,out);}try(ZipFile zip=new ZipFile(tmp)){Document container=xml(zipBytes(zip,"META-INF/container.xml"));NodeList roots=container.getElementsByTagNameNS("*","rootfile");if(roots.getLength()==0)throw new IOException("EPUB 缺少 rootfile");String opf=((Element)roots.item(0)).getAttribute("full-path");Document pkg=xml(zipBytes(zip,opf));Map<String,String> manifest=new HashMap<>();NodeList items=pkg.getElementsByTagNameNS("*","item");for(int i=0;i<items.getLength();i++){Element el=(Element)items.item(i);manifest.put(el.getAttribute("id"),el.getAttribute("href"));}String base=opf.contains("/")?opf.substring(0,opf.lastIndexOf('/')+1):"";NodeList spine=pkg.getElementsByTagNameNS("*","itemref");for(int i=0;i<spine.getLength();i++){Element ref=(Element)spine.item(i);String href=manifest.get(ref.getAttribute("idref"));if(href==null)continue;String path=normalize(base+href);ZipEntry ze=zip.getEntry(path);if(ze==null)continue;String html=new String(zipBytes(zip,path),StandardCharsets.UTF_8);String text=android.text.Html.fromHtml(html.replaceAll("(?is)<(script|style|nav)\\b[^>]*>.*?</\\1>"," "),android.text.Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("\\n{3,}","\n\n").trim();if(text.isEmpty())continue;String heading=path.substring(path.lastIndexOf('/')+1).replaceAll("(?i)\\.(xhtml|html|htm)$","");java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>").matcher(html);if(m.find()){String h=android.text.Html.fromHtml(m.group(1),android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();if(!h.isEmpty())heading=h;}addPart(text,heading,bodies,names);}}}finally{tmp.delete();}}
  private static void addPart(String s,String title,ArrayList<String>b,ArrayList<String>n){if(!s.trim().isEmpty()){b.add(s.trim());n.add(title);}}
  private static String normalize(String path)throws Exception{String s=new java.net.URI(null,null,"/"+path,null).normalize().getPath().substring(1);if(s.startsWith("../"))throw new IOException("非法 EPUB 路径");return s;}
  private static Document xml(byte[] bytes)throws Exception{String raw=new String(bytes,StandardCharsets.UTF_8);if(raw.matches("(?is).*<!\\s*(DOCTYPE|ENTITY)\\b.*"))throw new IOException("EPUB XML 含有不安全的实体声明");DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);try{f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);}catch(ParserConfigurationException ignored){}try{f.setFeature("http://xml.org/sax/features/external-general-entities",false);}catch(ParserConfigurationException ignored){}try{f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);}catch(ParserConfigurationException ignored){}DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((publicId,systemId)->new InputSource(new StringReader("")));return b.parse(new ByteArrayInputStream(bytes));}
  private static byte[] zipBytes(ZipFile z,String path)throws Exception{ZipEntry e=z.getEntry(path);if(e==null)throw new IOException("缺少 "+path);if(e.getSize()>8*1024*1024)throw new IOException("章节文件过大");try(InputStream in=z.getInputStream(e);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){out.write(buf,0,n);if(out.size()>8*1024*1024)throw new IOException("章节文件过大");}return out.toByteArray();}}
  private static void copy(InputStream in,OutputStream out)throws IOException{byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
  private static String readStream(InputStream in)throws Exception{if(in==null)throw new IOException("文件无法读取");try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){copy(input,out);return out.toString("UTF-8");}}
  private static String read(File f)throws Exception{try(InputStream in=new FileInputStream(f)){return readStream(in);}}
  private static void write(File f,String s)throws Exception{try(OutputStream out=new FileOutputStream(f)){out.write(s.getBytes(StandardCharsets.UTF_8));}}
  private static void deleteRecursive(File f){if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)deleteRecursive(c);}f.delete();}
  @Override public void onBackPressed(){js("backPressed");}
}
