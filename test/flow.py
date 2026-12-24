# Uses the app like its owner would: the page in a browser, the real scanning code behind it, a fake phone on disk.
# Needs: a JDK, and Python with playwright. Run it from the top folder of the project.
from playwright.sync_api import sync_playwright
import os, shutil, subprocess, tempfile, glob
SRC = 'app/src/main/java/io/github/mt24learning/eutaxia'
out, root = tempfile.mkdtemp(), tempfile.mkdtemp()
subprocess.run(['javac', '-d', out] + [f'{SRC}/{n}.java' for n in ('Scan', 'Held', 'Report')] + glob.glob('test/java/io/github/mt24learning/eutaxia/*.java'), check=True, stderr=subprocess.DEVNULL)
server = subprocess.Popen(['java', '-cp', out, 'io.github.mt24learning.eutaxia.LabServer', root, '8330', 'app/src/main/assets'], stdout=subprocess.PIPE, stderr=subprocess.DEVNULL, text=True); server.stdout.readline()
failed = []
def ok(name, passed, extra=''):
    print('PASS' if passed else 'FAIL', name, extra if not passed else '')
    if not passed: failed.append(name)
there = lambda p: os.path.exists(f'{root}/{p}')
try:
  with sync_playwright() as p:
    b = p.chromium.launch(); c = b.new_context(viewport={'width': 360, 'height': 700}, is_mobile=True, has_touch=True, locale='en'); c.add_init_script(path='test/mock.js'); g = c.new_page(); errors = []
    g.on('pageerror', lambda e: errors.append(str(e)))
    wait = g.wait_for_timeout; text = lambda q: g.inner_text(q).replace('\u00a0', ' ')
    asked = lambda: g.evaluate("(()=>{const x=new XMLHttpRequest();x.open('GET','/native/asked',false);x.send();return x.responseText.split('\\n')})()")
    group = lambda t: g.locator('details').filter(has=g.locator('summary b', has_text=t))
    tiles = lambda k='': g.locator(f'.tile{k}:not(.leaving)').count()
    U = 'http://localhost:8330/index.html'; g.goto(U); wait(300)
    ok('asks before it looks', g.is_visible('#ask') and not g.is_visible('#tabs') and 'no access to the internet' in text('#ask'))
    g.click('#ask button'); wait(250); ok('counts while it looks', 'seen' in text('#say') and not g.is_visible('#groups'), text('#say')); wait(2500)
    ok('says how much can go', text('#number') == '115' and text('#unit') == 'MB' and 'You will not miss it' in text('#say'), text('#number') + text('#unit'))
    ok('the board adds up', tiles() == 73 and '27 are free' in text('#legend'), (tiles(), text('#legend')))
    ok('largest group first', text('details:first-child summary b') == 'Left by removed apps')
    ok('nothing touched yet', there('Android/data/com.old.game') and there('Download/film.mp4.crdownload') and not there('Eutaxia'))

    group('Left by removed apps').locator('summary').click(); wait(200); ok('its tiles are pointed out', g.locator('.tile.picked').count() == 5, g.locator('.tile.picked').count())
    ok('explains', 'it starts fresh' in text('details[open] dl') and 'Apps you no longer have' in text('details[open] dl'))
    before = tiles('.safe'); g.locator('details[open] .go').click(); wait(1600)
    ok('folders of the removed app have left', not there('Android/data/com.old.game') and not there('Android/obb/com.old.game'))
    ok('to the holding folder, with their place', len(glob.glob(f'{root}/Eutaxia/Held until */Android/obb/com.old.game/main.obb')) == 1)
    ok('tiles left too', tiles('.safe') < before, (before, tiles('.safe'))); ok('says until when', '75 MB will leave on' in text('#shelf p'), text('#shelf p'))
    g.click('#bring'); wait(2800); ok('brought back', there('Android/obb/com.old.game/main.obb') and not there('Eutaxia') and not g.is_visible('#shelf') and text('#number') == '115')

    # deciding file by file
    g.check('[name=kind][value=call]'); wait(400); ok('your call has its own number', 'decision' in text('#say'), text('#number')); w = group('Old WhatsApp files'); w.locator('summary').click(); ok('nothing is ticked for you', w.locator('.go').is_disabled())
    w.locator('.do button').first.click(); wait(200); ok('all files listed', w.locator('.files li').count() == 3); w.locator('.files .name').first.click(); ok('a tap opens the file', any(a.startswith('open Android/media/com.whatsapp') for a in asked()), asked()[-1])
    w.locator('.files .folder').first.click(); ok('and its folder', asked()[-1].endswith('/WhatsApp Video'), asked()[-1])
    w.locator('.files li:not(.every) input').first.check(); g.evaluate('phone.returned()'); wait(200); ok('ticks survive a visit to another app', w.locator('.go').inner_text() == 'Delete 6\u00a0MB', w.locator('.go').inner_text())
    w.locator('.go').click(); wait(900); ok('only the ticked one left', not there('Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Video/VID-20250811.mp4') and there('WhatsApp/Media/WhatsApp Images/Sent/IMG-20250101.jpg'))
    cp = group('Exact copies'); cp.locator('summary').click(); cp.locator('.do button').first.click(); wait(150); ok('says which copy stays', 'Stays: DCIM/Camera/IMG_2041.jpg' in cp.inner_text()); cp.locator('.every input').check(); cp.locator('.go').click(); wait(900)
    ok('one copy stays', there('DCIM/Camera/IMG_2041.jpg') and not there('Download/IMG_2041 (1).jpg') and not there('WhatsApp/Media/WhatsApp Images/IMG-2041.jpg'))
    g.click('#free'); wait(200); ok('for good only after asking twice', g.is_visible('#shelf') and text('#free') == 'Delete for good?' and there('Eutaxia')); g.click('#free'); wait(150); ok('a double tap is one question', there('Eutaxia')); wait(900); g.click('#free'); wait(700); ok('then it is free', not there('Eutaxia') and not g.is_visible('#shelf'))

    # what the testers found, so that it stays found
    native = lambda *a: g.evaluate("a=>{const x=new XMLHttpRequest();x.open('GET','/native/'+a[0]+'/'+a.slice(1).map(encodeURIComponent).join('|'),false);x.send()}", list(a))
    g.check('[name=kind][value=safe]'); wait(300); e = group('Files with nothing inside'); e.locator('summary').click(); e.locator('.do button').first.click(); e.locator('.files li:not(.every) input').first.uncheck(); left = e.locator('.go').inner_text()
    g.check('[name=kind][value=call]'); wait(100); g.check('[name=kind][value=safe]'); wait(200); e = group('Files with nothing inside'); e.locator('summary').click(); ok('what was unticked stays unticked', e.locator('.go').inner_text() == left and not e.locator('.every input').is_checked(), e.locator('.go').inner_text())
    g.evaluate('window.slowMove=900'); e.locator('.go').click(); wait(200); others = g.locator('details .go:enabled').count(); g.evaluate("document.querySelectorAll('.files input').forEach(i=>i.click())"); ok('nothing else can be asked for while files move', others == 0 and g.locator('details .go:enabled').count() == 0, others); wait(1400); g.evaluate('window.slowMove=0')
    ok('only the ticked one moved', there('snaptube/download/SnapTube Audio/SABI_ MIA B.mp3') and not there('snaptube/download/SnapTube Audio/FUNK CRIMINAL(MP3_160K).mp3'))
    g.check('[name=kind][value=call]'); wait(200); d = group('Old downloads'); d.locator('summary').click(); d.locator('.do button').first.click(); native('touch', 'Download/report-2025.pdf'); d.locator('.every input').check(); d.locator('.go').click(); wait(900); ok('a file that changed stays, and that is said', there('Download/report-2025.pdf') and 'changed since the last look' in text('#stuck'), text('#stuck'))
    g.click('#bring'); wait(2800); ok('the message goes with the next step', not g.is_visible('#stuck'))

    # what only the apps can clear
    g.check('[name=kind][value=safe]'); wait(300); group('inside apps').locator('summary').click(); ok('sizes need a permission', 'Usage access' in text('details[open]')); g.locator('details[open] .go').click(); g.evaluate('phone.returned()'); wait(700)
    ok('then they are listed, still open', 'Maps' in text('details[open]') and 'Do not tap Clear data' in text('details[open]') and text('#number') == '176', text('#number')); g.locator('details[open] .name').first.click(); ok('leads to the settings of that app', asked()[-1] == 'appSettings org.maps')
    g.evaluate('phone.returned()'); wait(500); ok('looks again after the settings', asked()[-1] == 'measure')
    ok('back closes the open one', g.evaluate('goBack()') is True and g.evaluate('goBack()') is False)

    # everything safe, then the keep tab
    while g.locator('details .go:enabled').count() and g.locator('details').count() > 1:
        d = g.locator('details').filter(has=g.locator('.go')).filter(has_not=g.locator('.steps')).first; d.locator('summary').click(); d.locator('.go').click(); wait(700)
    kept = [q for q in ('DCIM/Camera/IMG_2041.jpg', 'Music/Iron.mp3', 'Documents/thesis.docx', 'WhatsApp/Databases/msgstore.db.crypt14', 'SomeApp/trash_database', 'SomeApp/77/P9D1_eguP', 'Download/.nomedia', 'Download/report-2025.pdf', 'Movies/holiday.mp4', 'Pictures/tiny-icon.png') if not there(q)]
    ok('all safe groups gone, nothing else', not kept, kept)
    g.check('[name=kind][value=keep]'); wait(300); ok('nothing to delete under keep', g.locator('#groups button').count() == 0 and 'Files I do not know' in text('#groups'))

    # languages
    for l, d, word in (('fr', 'ltr', 'à leur place'), ('ar', 'rtl', 'مكانها الصحيح')):
        (g.click('#language'), g.click(f'#languages [value={l}]')); wait(200); ok(f'{l}', g.get_attribute('html', 'dir') == d and word in text('#say') and asked()[-1] == f'language {l}')
        for k in ('safe', 'call', 'keep'): g.check(f'[name=kind][value={k}]'); wait(100); ok(f'{l} {k}: no leftover English', 'undefined' not in text('main') and not any(x in text('main') for x in ('Delete', 'files', 'your')), text('main')[:200])
    g.reload(); wait(2500); ok('language is remembered', g.get_attribute('html', 'lang') == 'ar')
    g.uncheck('#remind'); g.reload(); wait(2500); ok('reminder choice is remembered', not g.is_checked('#remind'))
    ok('no script errors', not errors, errors)
    for w_, h in ((320, 568), (360, 640), (412, 915), (800, 1200)):
        for l in ('en', 'fr', 'ar'):
            g.set_viewport_size({'width': w_, 'height': h}); (g.click('#language'), g.click(f'#languages [value={l}]')); g.check('[name=kind][value=call]'); wait(120)
            ok(f'{w_} wide, {l}: nothing sticks out', g.evaluate('document.documentElement.scrollWidth<=innerWidth') and g.evaluate("[...document.querySelectorAll('header *')].every(e=>{const r=e.getBoundingClientRect();return !r.width||(r.left>=-1&&r.right<=innerWidth+1)})"))
    b.close()
finally: server.kill(); shutil.rmtree(root, ignore_errors=True); shutil.rmtree(out, ignore_errors=True)
print('\nfailed:', failed or 'none')
