from pathlib import Path
from playwright.sync_api import sync_playwright
html=(Path(__file__).resolve().parents[1]/'app/src/main/assets/index.html').read_text()
with sync_playwright() as p:
 browser=p.chromium.launch(executable_path='/usr/bin/chromium',args=['--no-sandbox'])
 page=browser.new_page(viewport={'width':393,'height':852})
 errors=[];page.on('pageerror',lambda e:errors.append(str(e)))
 page.add_init_script('window.NativeReader={listBooks(){},appendChapter(){},goChapter(){},savePosition(){},getCover(){}}')
 page.goto('about:blank')
 page.evaluate("Object.defineProperty(window,'localStorage',{configurable:true,value:new Proxy({getItem(k){return this[k]??null},setItem(k,v){this[k]=String(v)},removeItem(k){delete this[k]}},{get(t,k){return t[k]??null},set(t,k,v){t[k]=String(v);return true}})})")
 page.set_content(html)
 page.evaluate("activeId='test';receiveChapter('Novel',0,2,'[[HTML]]<h2>Chapter One</h2><p>The enormous house was old.</p><p><em>She said</em> hello.</p><img src=\"data:image/png;base64,iVBORw0KGgo=\">',['One','Two'],0)")
 assert page.locator('.epub h2').count()==1
 assert page.locator('.epub em').count()==1
 assert page.locator('.epub img').count()==1
 page.locator('#prose .word').filter(has_text='enormous').first.click()
 assert page.locator('#options button').count()>=1
 page.locator('#options button').first.click()
 assert page.locator('#prose').inner_text().find('very big')>=0
 page.evaluate("localStorage.readMode='pages';applyMode()")
 page.wait_for_timeout(100)
 assert not errors,errors
 browser.close()
 print('PASS EPUB XHTML semantics, images, word replacement, paged mode')
