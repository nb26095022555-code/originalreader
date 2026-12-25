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
  private static final int PICK=9, PICK_DICTIONARY=10;
  private File library;
  private String currentId="";
  private int currentChapter=0;
  private volatile long chapterRequest=0;
  private volatile long bookGeneration=0;
  private final java.util.concurrent.ExecutorService positionWriter=java.util.concurrent.Executors.newSingleThreadExecutor();
  private static final long MAX_BOOK_BYTES=150L*1024*1024;
  private final ArrayList<String> chapterFiles=new ArrayList<>();
  private final ArrayList<String> chapterNames=new ArrayList<>();
  @Override public void onCreate(Bundle b){super.onCreate(b);library=new File(getFilesDir(),"library");library.mkdirs();
    getWindow().addFlags(android.view.WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
    getWindow().clearFlags(android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS|android.view.WindowManager.LayoutParams.FLAG_TRANSLUCENT_NAVIGATION);
    getWindow().setStatusBarColor(android.graphics.Color.rgb(246,240,223));
    getWindow().setNavigationBarColor(android.graphics.Color.rgb(246,240,223));
    getWindow().getDecorView().setSystemUiVisibility(android.view.View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR|android.view.View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    android.widget.FrameLayout root=new android.widget.FrameLayout(this);
    root.setBackgroundColor(android.graphics.Color.rgb(246,240,223));
    web=new WebView(this);
    web.setBackgroundColor(android.graphics.Color.rgb(246,240,223));
    root.addView(web,new android.widget.FrameLayout.LayoutParams(-1,-1));
    setContentView(root);
    if(android.os.Build.VERSION.SDK_INT>=30){
      root.setOnApplyWindowInsetsListener((v,insets)->{
        android.graphics.Insets bars=insets.getInsets(android.view.WindowInsets.Type.statusBars()|android.view.WindowInsets.Type.navigationBars()|android.view.WindowInsets.Type.displayCutout());
        root.setPadding(bars.left,bars.top,bars.right,bars.bottom);
        return insets;
      });
      root.post(root::requestApplyInsets);
    }else{
      root.setFitsSystemWindows(true);
    }
    WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(true);s.setAllowContentAccess(true);
    web.setWebViewClient(new WebViewClient());web.addJavascriptInterface(new Bridge(),"NativeReader");web.loadUrl("file:///android_asset/index.html");
  }
  private void js(String name,Object... args){JSONArray a=new JSONArray();for(Object v:args)a.put(v);ui.post(()->web.evaluateJavascript("window."+name+".apply(null,"+a.toString()+")",null));}
  class Bridge {
    @JavascriptInterface public void chooseDictionary(){ui.post(()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");startActivityForResult(i,PICK_DICTIONARY);});}
    @JavascriptInterface public void lookupOffline(String word){new Thread(()->{try{String key=word.toLowerCase(Locale.ROOT).replaceAll("[^a-z'-]","");String value=null;File custom=new File(getFilesDir(),"offline-dictionary.tsv");if(custom.isFile())value=lookupTsv(new FileInputStream(custom),key);if(value==null){try(InputStream in=getAssets().open("simple-dictionary.tsv")){value=lookupTsv(in,key);}}js("receiveOfflineDefinition",word,value==null?"":value);}catch(Exception e){js("receiveOfflineDefinition",word,"");}}).start();}
    @JavascriptInterface public void chooseBook(){ui.post(()->{Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT);i.addCategory(Intent.CATEGORY_OPENABLE);i.setType("*/*");i.putExtra(Intent.EXTRA_MIME_TYPES,new String[]{"application/epub+zip","text/plain","application/x-epub+zip"});startActivityForResult(Intent.createChooser(i,"选择 EPUB 或 TXT 电子书"),PICK);});}
    @JavascriptInterface public void getCover(String id){new Thread(()->{try{File f=new File(safeBook(id),"cover.img");if(!f.isFile()||f.length()>4*1024*1024)return;byte[] bytes=java.nio.file.Files.readAllBytes(f.toPath());String mime=bytes.length>3 && bytes[0]==(byte)0x89?"image/png":bytes.length>3 && bytes[0]=='R' && bytes[1]=='I'?"image/webp":new String(bytes,0,Math.min(bytes.length,200),StandardCharsets.UTF_8).contains("<svg")?"image/svg+xml":"image/jpeg";js("receiveCover",id,"data:"+mime+";base64,"+android.util.Base64.encodeToString(bytes,android.util.Base64.NO_WRAP));}catch(Exception ignored){}}).start();}
    @JavascriptInterface public void listBooks(){new Thread(()->{try{JSONArray books=new JSONArray();File[] dirs=library.listFiles();if(dirs!=null)for(File d:dirs){File meta=new File(d,"meta.json");if(meta.isFile()){JSONObject j=new JSONObject(read(meta));j.put("id",d.getName());books.put(j);}}js("receiveBooks",books);}catch(Exception e){js("showError",e.getMessage());}}).start();}
    @JavascriptInterface public void openBook(String id){new Thread(()->{try{final long generation=++bookGeneration;File d=safeBook(id);JSONObject meta=new JSONObject(read(new File(d,"meta.json")));JSONArray names=meta.getJSONArray("chapters");ArrayList<String> loadedNames=new ArrayList<>();for(int i=0;i<names.length();i++)loadedNames.add(names.getString(i));ui.post(()->{if(generation!=bookGeneration)return;chapterRequest++;chapterFiles.clear();chapterNames.clear();for(int i=0;i<loadedNames.size();i++){chapterFiles.add("chapter-"+i+".txt");chapterNames.add(loadedNames.get(i));}currentId=id;int index=Math.max(0,Math.min(meta.optInt("chapter",0),chapterFiles.size()-1));loadChapter(index);});}catch(Exception e){js("showError",e.getMessage());}}).start();}
    @JavascriptInterface public void goChapter(int n){ui.post(()->loadChapter(n));}
    @JavascriptInterface public void appendChapter(int n){new Thread(()->{try{String id=currentId;long generation=chapterRequest;if(n<0||n>=chapterNames.size()||id.isEmpty())return;String heading=chapterNames.get(n);String body=read(new File(safeBook(id),"chapter-"+n+".txt"));if(id.equals(currentId)&&generation==chapterRequest)ui.post(()->{if(id.equals(currentId)&&generation==chapterRequest)js("receiveAppendedChapter",n,heading,body);});}catch(Exception e){js("showError",e.getMessage());}}).start();}
    @JavascriptInterface public void savePosition(int chapter,int offset){
      final String id=currentId;
      if(id.isEmpty()||chapter<0||offset<0)return;
      // Serialize writes; a pending save must not be silently dropped when a chapter changes.
      positionWriter.execute(()->{try{
        File f=new File(safeBook(id),"meta.json");
        synchronized(MainActivity.this){
          if(!f.isFile())return;
          JSONObject j=new JSONObject(read(f));
          int count=j.getJSONArray("chapters").length();
          if(chapter>=count)return;
          j.put("chapter",chapter);j.put("offset",offset);
          j.put("lastRead",System.currentTimeMillis());
          atomicWrite(f,j.toString());
        }
      }catch(Exception ignored){}});
    }
    @JavascriptInterface public void deleteBook(String id){new Thread(()->{try{deleteRecursive(safeBook(id));js("libraryChanged");}catch(Exception e){js("showError",e.getMessage());}}).start();}
  }
  private File safeBook(String id)throws IOException{if(!id.matches("[a-zA-Z0-9_-]+"))throw new IOException("无效图书编号");return new File(library,id);}
  private synchronized void loadChapter(int n){if(n<0||n>=chapterFiles.size())return;currentChapter=n;final String id=currentId;final long request=++chapterRequest;new Thread(()->{try{File dir=safeBook(id);JSONObject meta=new JSONObject(read(new File(dir,"meta.json")));String body=read(new File(dir,"chapter-"+n+".txt"));int offset=n==meta.optInt("chapter",0)?meta.optInt("offset",0):0;if(request==chapterRequest && id.equals(currentId))js("receiveChapter",meta.optString("title"),n,chapterFiles.size(),body,new JSONArray(chapterNames),offset);}catch(Exception e){js("showError",e.getMessage());}}).start();}
  private static String lookupTsv(InputStream in,String key)throws IOException{try(BufferedReader r=new BufferedReader(new InputStreamReader(in,StandardCharsets.UTF_8))){String line;while((line=r.readLine())!=null){int tab=line.indexOf('\t');if(tab>0&&line.substring(0,tab).equalsIgnoreCase(key))return line.substring(tab+1);}}return null;}
  private void importDictionary(Uri uri){new Thread(()->{try{File target=new File(getFilesDir(),"offline-dictionary.tsv");File tmp=new File(getFilesDir(),"offline-dictionary.tmp");int count=0;try(BufferedReader in=new BufferedReader(new InputStreamReader(getContentResolver().openInputStream(uri),StandardCharsets.UTF_8));BufferedWriter out=new BufferedWriter(new OutputStreamWriter(new FileOutputStream(tmp),StandardCharsets.UTF_8))){String line;long size=0;while((line=in.readLine())!=null){size+=line.length()*3L;if(size>20L*1024*1024)throw new IOException("词典文本不能超过 20MB");int tab=line.indexOf('\t');if(tab>0&&line.substring(0,tab).matches("[A-Za-z][A-Za-z'-]{0,70}")&&!line.substring(tab+1).trim().isEmpty()){out.write(line);out.newLine();count++;}}}if(count==0)throw new IOException("需要 UTF-8 TSV：每行 单词、Tab、英文释义");if(target.exists()&&!target.delete())throw new IOException("无法替换旧词典");if(!tmp.renameTo(target))throw new IOException("词典保存失败");js("offlineDictionaryImported",count);}catch(Exception e){js("offlineDictionaryError",e.getMessage());}}).start();}
  @Override protected void onActivityResult(int req,int result,Intent data){super.onActivityResult(req,result,data);if(result!=RESULT_OK||data==null||data.getData()==null)return;if(req==PICK_DICTIONARY){importDictionary(data.getData());return;}if(req!=PICK)return;Uri uri=data.getData();String name="book";try(Cursor c=getContentResolver().query(uri,null,null,null,null)){if(c!=null&&c.moveToFirst()){int col=c.getColumnIndex(OpenableColumns.DISPLAY_NAME);if(col>=0)name=c.getString(col);}}catch(Exception ignored){}final String title=name;js("importStarted");new Thread(()->{File dest=null;try{String id=UUID.randomUUID().toString().replace("-","");dest=safeBook(id);dest.mkdirs();ArrayList<String> bodies=new ArrayList<>(),names=new ArrayList<>();if(title.toLowerCase(Locale.ROOT).endsWith(".epub"))parseEpub(uri,bodies,names,dest);else if(title.toLowerCase(Locale.ROOT).endsWith(".txt"))parseTxt(uri,bodies,names);else throw new IOException("仅支持 EPUB 或 TXT 文件");if(bodies.isEmpty())throw new IOException("没有找到可读取的正文");for(int i=0;i<bodies.size();i++)write(new File(dest,"chapter-"+i+".txt"),bodies.get(i));JSONObject meta=new JSONObject();meta.put("title",title.replaceAll("(?i)\\.(epub|txt)$",""));meta.put("chapters",new JSONArray(names));meta.put("chapter",0);meta.put("offset",0);meta.put("lastRead",System.currentTimeMillis());File info=new File(dest,"opf-meta.json");if(info.isFile()){JSONObject extra=new JSONObject(read(info));if(extra.optString("title").length()>0)meta.put("title",extra.getString("title"));if(extra.optString("author").length()>0)meta.put("author",extra.getString("author"));info.delete();}write(new File(dest,"meta.json"),meta.toString());js("importFinished",id);}catch(Exception e){if(dest!=null)deleteRecursive(dest);js("showError","导入失败："+e.getMessage());}}).start();}
  private void parseTxt(Uri uri,ArrayList<String> bodies,ArrayList<String> names)throws Exception{String txt;try(InputStream in=getContentResolver().openInputStream(uri)){txt=readStream(in);}String[] lines=txt.replace("\r\n","\n").split("\n",-1);StringBuilder part=new StringBuilder();String name="正文";for(String line:lines){boolean heading=line.trim().matches("(?i)^(chapter\\s+([0-9ivxlcdm]+|one|two|three|four|five|six|seven|eight|nine|ten)\\b.*|第[一二三四五六七八九十百千万零0-9]+[章节回卷].*)$");if(heading&&part.length()>0){addPart(part.toString(),name,bodies,names);part.setLength(0);name=line.trim();}part.append(line).append('\n');if(part.length()>25000){addPart(part.toString(),name,bodies,names);part.setLength(0);name=name+"（续）";}}addPart(part.toString(),name,bodies,names);}
  private void parseEpub(Uri uri,ArrayList<String> bodies,ArrayList<String> names,File dest)throws Exception{File tmp=File.createTempFile("epub-",".zip",getCacheDir());try{try(InputStream in=getContentResolver().openInputStream(uri);OutputStream out=new FileOutputStream(tmp)){if(in==null)throw new IOException("无法打开文件");copyLimited(in,out,150L*1024*1024);}try(ZipFile zip=new ZipFile(tmp)){Document container=xml(zipBytes(zip,"META-INF/container.xml"));NodeList roots=container.getElementsByTagNameNS("*","rootfile");if(roots.getLength()==0)throw new IOException("EPUB 缺少 rootfile");String opf=((Element)roots.item(0)).getAttribute("full-path");Document pkg=xml(zipBytes(zip,opf));
        JSONObject extra=new JSONObject();NodeList titles=pkg.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/","title");
        NodeList authors=pkg.getElementsByTagNameNS("http://purl.org/dc/elements/1.1/","creator");
        if(titles.getLength()>0)extra.put("title",titles.item(0).getTextContent().trim());
        if(authors.getLength()>0)extra.put("author",authors.item(0).getTextContent().trim());
        write(new File(dest,"opf-meta.json"),extra.toString());
        Map<String,String> manifest=new HashMap<>();NodeList items=pkg.getElementsByTagNameNS("*","item");String coverHref=null,navHref=null,ncxHref=null;for(int i=0;i<items.getLength();i++){Element el=(Element)items.item(i);manifest.put(el.getAttribute("id"),el.getAttribute("href"));if(Arrays.asList(el.getAttribute("properties").split("\\s+")).contains("cover-image"))coverHref=el.getAttribute("href");if(Arrays.asList(el.getAttribute("properties").split("\\s+")).contains("nav"))navHref=el.getAttribute("href");if("application/x-dtbncx+xml".equals(el.getAttribute("media-type")))ncxHref=el.getAttribute("href");}if(coverHref==null){NodeList metas=pkg.getElementsByTagNameNS("*","meta");for(int k=0;k<metas.getLength();k++){Element el=(Element)metas.item(k);if("cover".equalsIgnoreCase(el.getAttribute("name"))){coverHref=manifest.get(el.getAttribute("content"));break;}}}if(coverHref==null){for(int k=0;k<items.getLength();k++){Element item=(Element)items.item(k);String href=item.getAttribute("href");String media=item.getAttribute("media-type");if(media.startsWith("image/")&&href.toLowerCase(Locale.ROOT).matches(".*(cover|front).*")){coverHref=href;break;}}}String base=opf.contains("/")?opf.substring(0,opf.lastIndexOf('/')+1):"";
        if(coverHref==null){
          // EPUB2 books frequently place the cover only in the first spine XHTML.
          NodeList refs=pkg.getElementsByTagNameNS("*","itemref");
          if(refs.getLength()>0){String first=manifest.get(((Element)refs.item(0)).getAttribute("idref"));
            if(first!=null){try{String pagePath=resolveEpubPath(base,first);String page=new String(zipBytes(zip,pagePath),StandardCharsets.UTF_8);
              java.util.regex.Matcher im=java.util.regex.Pattern.compile("(?is)<(?:img|image|object)\\b[^>]*?(?:(?:xlink:)?href|src|data)\\s*=\\s*[\"']([^\"']+)[\"']").matcher(page);
              if(im.find()){String parent=pagePath.contains("/")?pagePath.substring(0,pagePath.lastIndexOf('/')+1):"";
                String candidate=resolveEpubPath(parent,im.group(1));
                if(candidate.toLowerCase(Locale.ROOT).matches(".*\\.(png|jpe?g|webp|svg)$")&&zip.getEntry(candidate)!=null){
                  byte[] bytes=zipBytes(zip,candidate);if(bytes.length<=4*1024*1024){try(OutputStream o=new FileOutputStream(new File(dest,"cover.img"))){o.write(bytes);}}}
              }
            }catch(Exception ignored){}}
          }
        }
        if(coverHref!=null){try{String cp=resolveEpubPath(base,coverHref);String low=cp.toLowerCase(Locale.ROOT);if(low.endsWith(".jpg")||low.endsWith(".jpeg")||low.endsWith(".png")||low.endsWith(".webp")||low.endsWith(".svg")){byte[] image=zipBytes(zip,cp);if(image.length<=4*1024*1024){try(OutputStream o=new FileOutputStream(new File(dest,"cover.img"))){o.write(image);}}}}catch(Exception ignored){}}
        Map<String,String> navigation=new HashMap<>();
        try{String nav=navHref!=null?navHref:ncxHref;if(nav!=null){String navPath=resolveEpubPath(base,nav);String navBase=navPath.contains("/")?navPath.substring(0,navPath.lastIndexOf('/')+1):"";
          if(navHref!=null){Document navDoc=xml(zipBytes(zip,navPath));NodeList navs=navDoc.getElementsByTagNameNS("*","nav");for(int ni=0;ni<navs.getLength();ni++){Element navEl=(Element)navs.item(ni);String type=navEl.getAttributeNS("http://www.idpf.org/2007/ops","type")+" "+navEl.getAttribute("epub:type")+" "+navEl.getAttribute("role");if(!type.contains("toc")&&navs.getLength()>1)continue;NodeList links=navEl.getElementsByTagNameNS("*","a");for(int li=0;li<links.getLength();li++){Element a=(Element)links.item(li);String href=a.getAttribute("href");if(href.isEmpty()||href.startsWith("http:")||href.startsWith("https:"))continue;String decoded=java.net.URLDecoder.decode(href.split("#")[0],"UTF-8");if(decoded.isEmpty())continue;String label=a.getTextContent().replaceAll("\\s+"," ").trim();if(!label.isEmpty())navigation.putIfAbsent(resolveEpubPath(navBase,decoded),label);}}}
          else{Document navDoc=xml(zipBytes(zip,navPath));NodeList points=navDoc.getElementsByTagNameNS("*","navPoint");for(int k=0;k<points.getLength();k++){Element pt=(Element)points.item(k);NodeList content=pt.getElementsByTagNameNS("*","content"),labels=pt.getElementsByTagNameNS("*","text");if(content.getLength()>0&&labels.getLength()>0){String src=((Element)content.item(0)).getAttribute("src").split("#")[0];String label=labels.item(0).getTextContent().trim();if(!label.isEmpty())navigation.put(resolveEpubPath(navBase,src),label);}}}
        }}catch(Exception ignored){}
        NodeList spine=pkg.getElementsByTagNameNS("*","itemref");for(int i=0;i<spine.getLength();i++){Element ref=(Element)spine.item(i);String href=manifest.get(ref.getAttribute("idref"));if(href==null)continue;String path=resolveEpubPath(base,href);ZipEntry ze=zip.getEntry(path);if(ze==null)continue;String html=new String(zipBytes(zip,path),StandardCharsets.UTF_8);String text;try{text="[[HTML]]"+renderEpubXhtml(xml(html.getBytes(StandardCharsets.UTF_8)),zip,path);}catch(Exception parseFailure){text=android.text.Html.fromHtml(html.replaceAll("(?is)<(script|style|nav)\\b[^>]*>.*?</\\1>"," "),android.text.Html.FROM_HTML_MODE_LEGACY).toString().replaceAll("\\n{3,}","\\n\\n").trim();}if(text.isEmpty() || (text.length()<180 && html.matches("(?is).*<(?:img|image|object)\\b.*"))){
            java.util.regex.Matcher image=java.util.regex.Pattern.compile("(?is)<(?:img|image|object)\\b[^>]*?(?:(?:xlink:)?href|src|data)\\s*=\\s*[\"']([^\"']+)[\"']").matcher(html);
            if(image.find()){
              String target=image.group(1);int hash=target.indexOf('#');if(hash>=0)target=target.substring(0,hash);
              String parent=path.contains("/")?path.substring(0,path.lastIndexOf('/')+1):"";
              String imagePath=resolveEpubPath(parent,target);ZipEntry ie=zip.getEntry(imagePath);
              if(ie!=null){String low=imagePath.toLowerCase(Locale.ROOT);String mime=low.endsWith(".png")?"image/png":low.endsWith(".jpg")||low.endsWith(".jpeg")?"image/jpeg":low.endsWith(".webp")?"image/webp":low.endsWith(".svg")?"image/svg+xml":null;
                if(mime!=null && ie.getSize()<1500*1024){byte[] img=zipBytes(zip,imagePath);text="[[COVER_DATA:"+mime+":"+android.util.Base64.encodeToString(img,android.util.Base64.NO_WRAP)+"]]";}
              }
            }
          }
          if(text.isEmpty())continue;String heading=path.substring(path.lastIndexOf('/')+1).replaceAll("(?i)\\.(xhtml|html|htm)$","");java.util.regex.Matcher m=java.util.regex.Pattern.compile("(?is)<h[1-3][^>]*>(.*?)</h[1-3]>").matcher(html);if(m.find()){String h=android.text.Html.fromHtml(m.group(1),android.text.Html.FROM_HTML_MODE_LEGACY).toString().trim();if(!h.isEmpty())heading=h;}addPart(text,navigation.containsKey(path)?navigation.get(path):heading,bodies,names);}}}finally{tmp.delete();}}

  // Allowlisted XHTML renderer: preserves paragraphs, emphasis, headings, lists, and inline illustrations.
  // No scripts, event attributes, external links or executable EPUB CSS are copied to WebView.
  private static String renderEpubXhtml(Document doc,ZipFile zip,String path)throws Exception{
    NodeList bodies=doc.getElementsByTagNameNS("*","body");
    if(bodies.getLength()==0)throw new IOException("Missing XHTML body");
    StringBuilder out=new StringBuilder();String base=path.contains("/")?path.substring(0,path.lastIndexOf('/')+1):"";
    NodeList nodes=bodies.item(0).getChildNodes();for(int i=0;i<nodes.getLength();i++)appendXhtml(nodes.item(i),out,zip,base);
    return out.toString();
  }
  private static void appendXhtml(Node node,StringBuilder out,ZipFile zip,String base)throws Exception{
    if(node.getNodeType()==Node.TEXT_NODE){escapeText(node.getNodeValue(),out);return;}
    if(node.getNodeType()!=Node.ELEMENT_NODE)return;
    Element e=(Element)node;String tag=e.getLocalName();if(tag==null)tag=e.getTagName();tag=tag.toLowerCase(Locale.ROOT);
    if(Arrays.asList("script","style","iframe","form","object","audio","video","nav","metadata").contains(tag))return;
    if(tag.equals("img")||tag.equals("image")){
      String src=e.getAttribute("src");if(src.isEmpty())src=e.getAttributeNS("http://www.w3.org/1999/xlink","href");
      if(src.isEmpty())src=e.getAttribute("href");
      if(!src.isEmpty()&&!src.contains(":")&&!src.startsWith("/"))try{
        String resolved=resolveEpubPath(base,src);String low=resolved.toLowerCase(Locale.ROOT);
        String mime=low.endsWith(".png")?"image/png":low.endsWith(".jpg")||low.endsWith(".jpeg")?"image/jpeg":low.endsWith(".webp")?"image/webp":low.endsWith(".gif")?"image/gif":null;
        if(mime!=null){byte[] data=zipBytes(zip,resolved);if(data.length<=1024*1024){out.append("<img loading=\"lazy\" alt=\"");escapeText(e.getAttribute("alt"),out);out.append("\" src=\"data:").append(mime).append(";base64,").append(android.util.Base64.encodeToString(data,android.util.Base64.NO_WRAP)).append("\">");}}
      }catch(Exception ignored){}return;
    }
    if(tag.equals("br")||tag.equals("hr")){out.append('<').append(tag).append('>');return;}
    String allowed=" p div span h1 h2 h3 h4 h5 h6 em strong i b u s blockquote pre code ul ol li sup sub section article figure figcaption table thead tbody tr td th ";
    boolean keep=allowed.contains(" "+tag+" ");if(keep)out.append('<').append(tag).append('>');
    NodeList children=node.getChildNodes();for(int i=0;i<children.getLength();i++)appendXhtml(children.item(i),out,zip,base);
    if(keep)out.append("</").append(tag).append('>');
  }
  private static void escapeText(String text,StringBuilder out){if(text==null)return;for(int i=0;i<text.length();i++){char c=text.charAt(i);switch(c){case '&':out.append("&amp;");break;case '<':out.append("&lt;");break;case '>':out.append("&gt;");break;case '"':out.append("&quot;");break;default:out.append(c);}}}
  private static void addPart(String s,String title,ArrayList<String>b,ArrayList<String>n){if(!s.trim().isEmpty()){b.add(s.trim());n.add(title);}}
  private static String resolveEpubPath(String base,String href)throws Exception{
    String clean=href.split("#",2)[0].split("\\?",2)[0];
    clean=java.net.URLDecoder.decode(clean.replace("+","%2B"),"UTF-8");
    return normalize(base+clean);
  }
  private static String normalize(String path)throws Exception{String[] segments=path.replace('\\','/').split("/");
    ArrayDeque<String> parts=new ArrayDeque<>();
    for(String seg:segments){if(seg.isEmpty()||seg.equals("."))continue;if(seg.equals("..")){if(parts.isEmpty())throw new IOException("非法 EPUB 路径");parts.removeLast();}else parts.add(seg);}
    return String.join("/",parts);}
  private static Document xml(byte[] bytes)throws Exception{String raw=new String(bytes,StandardCharsets.UTF_8);if(raw.matches("(?is).*<!\\s*(DOCTYPE|ENTITY)\\b.*"))throw new IOException("EPUB XML 含有不安全的实体声明");DocumentBuilderFactory f=DocumentBuilderFactory.newInstance();f.setNamespaceAware(true);try{f.setXIncludeAware(false);}catch(Exception ignored){}try{f.setExpandEntityReferences(false);}catch(Exception ignored){}try{f.setFeature("http://apache.org/xml/features/disallow-doctype-decl",true);}catch(Exception ignored){}try{f.setFeature("http://xml.org/sax/features/external-general-entities",false);}catch(Exception ignored){}try{f.setFeature("http://xml.org/sax/features/external-parameter-entities",false);}catch(Exception ignored){}DocumentBuilder b=f.newDocumentBuilder();b.setEntityResolver((publicId,systemId)->new InputSource(new StringReader("")));return b.parse(new ByteArrayInputStream(bytes));}
  private static byte[] zipBytes(ZipFile z,String path)throws Exception{ZipEntry e=z.getEntry(path);if(e==null)throw new IOException("缺少 "+path);if(e.getSize()>8*1024*1024)throw new IOException("EPUB 文件条目过大");try(InputStream in=z.getInputStream(e);ByteArrayOutputStream out=new ByteArrayOutputStream()){byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1){out.write(buf,0,n);if(out.size()>8*1024*1024)throw new IOException("章节文件过大");}return out.toByteArray();}}
  private static void copyLimited(InputStream in,OutputStream out,long max)throws IOException{byte[] buf=new byte[8192];int n;long count=0;while((n=in.read(buf))!=-1){count+=n;if(count>max)throw new IOException("文件超过导入大小限制");out.write(buf,0,n);}}
  private static void copy(InputStream in,OutputStream out)throws IOException{byte[] buf=new byte[8192];int n;while((n=in.read(buf))!=-1)out.write(buf,0,n);}
  private static String readStream(InputStream in)throws Exception{if(in==null)throw new IOException("文件无法读取");try(InputStream input=in;ByteArrayOutputStream out=new ByteArrayOutputStream()){copyLimited(input,out,40L*1024*1024);return out.toString("UTF-8");}}
  private static String read(File f)throws Exception{try(InputStream in=new FileInputStream(f)){return readStream(in);}}
  private static void atomicWrite(File f,String data)throws Exception{
    File tmp=new File(f.getParentFile(),f.getName()+".tmp");
    write(tmp,data);
    if(!tmp.renameTo(f)){
      try(InputStream in=new FileInputStream(tmp);OutputStream out=new FileOutputStream(f)) {copy(in,out);}
      tmp.delete();
    }
  }
  private static void write(File f,String s)throws Exception{try(OutputStream out=new FileOutputStream(f)){out.write(s.getBytes(StandardCharsets.UTF_8));}}
  private static void deleteRecursive(File f){if(f.isDirectory()){File[] children=f.listFiles();if(children!=null)for(File c:children)deleteRecursive(c);}f.delete();}
  @Override protected void onDestroy(){positionWriter.shutdown();super.onDestroy();}
  @Override public void onBackPressed(){js("backPressed");}
}
