"""Browser regression checks for the offline reading surface."""
from pathlib import Path
from playwright.sync_api import sync_playwright

HTML = (Path(__file__).resolve().parents[1] / 'app/src/main/assets/index.html').read_text()
with sync_playwright() as playwright:
    browser = playwright.chromium.launch(executable_path='/usr/bin/chromium', headless=True, args=['--no-sandbox'])
    page = browser.new_page(viewport={'width':393,'height':852}, device_scale_factor=1)
    errors = []
    saved = []
    page.on('pageerror', lambda error: errors.append(str(error)))
    page.add_init_script('''
      window.NativeReader = {
        listBooks(){}, openBook(){}, chooseBook(){}, getCover(){}, deleteBook(){},
        appendChapter(n){window.receiveAppendedChapter(n,'Chapter '+n,'Some more words. '.repeat(250))},
        goChapter(n){window.receiveChapter('Test',n,4,'Words and reading. '.repeat(400),['One','Two','Three','Four'],0)},
        savePosition(ch,off){window.__saved.push([ch,off])}
      };
      window.__saved=[];
    ''')
    page.goto('about:blank')
    page.evaluate("Object.defineProperty(window,'localStorage',{configurable:true,value:new Proxy({getItem(k){return this[k]??null},setItem(k,v){this[k]=String(v)},removeItem(k){delete this[k]}},{get(t,k){return t[k]??null},set(t,k,v){t[k]=String(v);return true}})})")
    page.set_content(HTML)
    page.evaluate("activeId='book1';receiveChapter('Test',0,4,'Words and reading. '.repeat(400),['One','Two','Three','Four'],0)")
    page.wait_for_timeout(400)
    assert page.locator('#reading').is_visible(), 'reader did not open'
    page.evaluate("$('page').scrollTop=$('page').scrollHeight;maybeAppend()")
    page.wait_for_timeout(400)
    assert page.locator('.nextChapter').count() >= 1, 'continuous scroll did not append'
    page.evaluate("$('page').scrollTop=chapterTop(document.querySelector('.nextChapter'))+120;save()")
    assert page.evaluate('window.__saved.at(-1)[0]') >= 1, 'appended chapter reading position not tracked'
    page.evaluate("setMode('pages')")
    page.wait_for_timeout(350)
    assert 'paged' in page.locator('#reading').get_attribute('class'), 'paged mode not activated'
    assert page.evaluate("$('prose').scrollWidth>$('prose').clientWidth"), 'horizontal pages not laid out'
    page.evaluate('pageTurn(1)')
    page.wait_for_timeout(400)
    assert page.evaluate("$('prose').scrollLeft") > 0, 'page turn did not advance'
    page.evaluate("openSheet('toc')")
    assert page.locator('[data-ch]').count() == 4, 'table of contents missing'
    assert not errors, f'JavaScript exceptions: {errors}'
    print('PASS: open, continuous chapters, position, horizontal paging, TOC, JS exceptions')
    browser.close()
