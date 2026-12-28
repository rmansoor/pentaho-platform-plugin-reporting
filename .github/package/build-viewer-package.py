#!/usr/bin/env python3
# SPDX-FileCopyrightText: 2026 CrossWalk Data
# SPDX-License-Identifier: LicenseRef-CrossWalk-Proprietary
# Builds the reporting plugin's web package, classic-core-platform-plugin-package.zip: the folder the Pentaho Server
# ships as pentaho-solutions/system/reporting (CWBA-749, CWBA-835).
#
# The server build takes this package from rmansoor/pentaho-platform's registry. Until now that was only the stock
# upload of 2026-11-29, so no change to this repository's web files (report.html, the report viewer's JavaScript,
# settings.xml) reached a server. This repository's CI can't run the JavaScript build that makes the package (it needs
# pentaho-js-build and the dojo, common-ui and requirejs webjars), so the package is made from the stock one:
#
#   1. Every file in it is replaced by its copy in this repository's source (COPIES: files the core build copies
#      under another name). A file with no source copy fails the build, except the two generated bundles in
#      reportviewer/compressed.
#   2. The two bundles get BUNDLE_PATCHES: exact text replacements that do in the minified code what the source change
#      does. Each must match exactly once in each bundle, or the build fails: then the stock bundle or the source moved
#      and the patch must be redone.
#   3. CHECKS: what the server build checks again (rmansoor/pentaho-platform .github/check-patched-jars.py).
#   4. ADDED: files the stock package doesn't have, added from the source. Step 1 only replaces what the stock zip holds,
#      so without this a new file never reached the server: the manifest (CWBA-1116) was missing, and the server
#      refused Studio Reporting, which requires the runtime's permissions.
#
# Usage: build-viewer-package.py <stock zip> <repository root> <output zip>
import sys
import zipfile

STOCK_SHA256 = '14a63abd4919ed73569eded160fdf2375e64018426d227d4f754a8c5a1e7c1f6'
BUNDLES = ('reporting/reportviewer/compressed/reportviewer-app.js',
           'reporting/reportviewer/compressed/reportviewer-main-module.js')
# files the core build copies unchanged into reportviewer/compressed (core/pom.xml, execution "compressed")
COPIES = {'reporting/reportviewer/compressed/formatter.js': 'core/src/main/javascript/reportviewer/formatter.js'}
# package path prefix -> source folder
SOURCES = (('reporting/reportviewer/', 'core/src/main/javascript/reportviewer/'),
           ('reporting/', 'assemblies/web/src/main/resources/package-res/'))

# (why, old, new). The same in both bundles; both hold the whole viewer module.
BUNDLE_PATCHES = (
    # CWBA-749: POST with the session's CSRF token, shared by the save and "clear cache" (reportviewer.js _csrfPost,
    # _saveOutput)
    ('CWBA-749 _csrfPost and _saveOutput',
     '_getAutoScheduleScreenBtnCallbacks:function',
     '_csrfPost:function(u,c,m){var k=window.pho&&pho.csrfUtil?pho.csrfUtil.getToken(u):null;return pentahoPost(u,"",c,m,k)},'
     '_saveOutput:function(u){this._csrfPost(u,void 0,"text/text")},_getAutoScheduleScreenBtnCallbacks:function'),
    # CWBA-749: "Run in background" saves with POST, not GET (_getScheduleScreenBtnCallbacks)
    ('CWBA-749 save in place with POST',
     'pentahoGet(e,"confirm="+!n.reportPrompt._promptForLocation)',
     'n._saveOutput(e+"?confirm="+!n.reportPrompt._promptForLocation)'),
    # CWBA-749: the save after the location prompt (_getAutoScheduleScreenBtnCallbacks)
    ('CWBA-749 save after the location prompt with POST',
     'pentahoGet(e,"confirm=true")',
     'n._saveOutput(e+"?confirm=true")'),
    # CWBA-749: "clear cache" sends the token (clearReportCache)
    ('CWBA-749 clear cache with the token',
     'setTimeout(function(){pentahoPost(e.substring(0,e.indexOf("/api/repos"))+"/plugin/reporting/api/cache/clear","",t,"text/text")}',
     'setTimeout(function(){this._csrfPost(e.substring(0,e.indexOf("/api/repos"))+"/plugin/reporting/api/cache/clear",t,"text/text")}.bind(this)'),
)

# package path -> source file: files the stock package doesn't have
ADDED = {'reporting/helix-plugin.json': 'assemblies/web/src/main/resources/package-res/helix-plugin.json',
         # CWBA-1201: the parameter panel's own stylesheet, in the console's look
         'reporting/reportviewer/console-look.css': 'core/src/main/javascript/reportviewer/console-look.css'}

# (file, text that must be there, text that must not be there)
CHECKS = (
    [(b, '_csrfPost', 'pentahoGet(e,"confirm=') for b in BUNDLES] +
    [('reporting/reportviewer/reportviewer.js', '_csrfPost', 'pentahoGet(urlSchedule'),
     ('reporting/reportviewer/report.html', None, 'content/pentaho-cdf/'),  # CWBA-835
     ('reporting/settings.xml', '<max-age>86400</max-age>', None),           # CWBA-749: one day, not a month
     ('reporting/helix-plugin.json', '"id": "reporting"', None),             # CWBA-1116: the runtime's manifest
     ('reporting/reportviewer/report.html', 'reportviewer/console-look.css', None),  # CWBA-1201: the panel's look
     ('reporting/reportviewer/console-look.css', '--cw-accent', None)]
)


def main(stock, root, out):
    import hashlib
    data = open(stock, 'rb').read()
    got = hashlib.sha256(data).hexdigest()
    if got != STOCK_SHA256:
        sys.exit(f'{stock}: sha256 {got}, expected the stock upload {STOCK_SHA256}')
    files = {}
    changed = []
    with zipfile.ZipFile(stock) as z:
        for info in z.infolist():
            body = z.read(info)
            if not info.is_dir():
                if info.filename in BUNDLES:
                    text = body.decode('utf-8')
                    for why, old, new in BUNDLE_PATCHES:
                        n = text.count(old)
                        if n != 1:
                            sys.exit(f'{info.filename}: "{why}" matches {n} times, not once')
                        text = text.replace(old, new)
                    body = text.encode('utf-8')
                else:
                    src = root + '/' + COPIES[info.filename] if info.filename in COPIES else next(
                        (root + '/' + folder + info.filename[len(prefix):]
                         for prefix, folder in SOURCES if info.filename.startswith(prefix)), None)
                    try:
                        body_src = open(src, 'rb').read() if src else None
                    except FileNotFoundError:
                        body_src = None
                    if body_src is None:
                        sys.exit(f'{info.filename}: no copy in the source ({src})')
                    body = body_src
                if body != z.read(info):
                    changed.append(info.filename)
            files[info.filename] = (info, body)
    for name, path in ADDED.items():
        if name in files:
            sys.exit(f'{name}: the stock package has it now; move it from ADDED')
        try:
            body = open(root + '/' + path, 'rb').read()
        except FileNotFoundError:
            sys.exit(f'{name}: no source ({path})')
        # dated like the stock entries, so the result still depends only on the source
        info = zipfile.ZipInfo(name, date_time=next(iter(files.values()))[0].date_time)
        info.external_attr = 0o644 << 16
        files[name] = (info, body)
        changed.append(name + ' (added)')
    for name, must, must_not in CHECKS:
        text = files[name][1].decode('utf-8')
        if must and must not in text:
            sys.exit(f'{name}: no "{must}"')
        if must_not and must_not in text:
            sys.exit(f'{name}: still has "{must_not}"')
    with zipfile.ZipFile(out, 'w', zipfile.ZIP_DEFLATED) as z:
        # same entries, order and dates as the stock zip, so the result depends only on the source
        for info, body in files.values():
            z.writestr(info, body, compress_type=zipfile.ZIP_STORED if info.is_dir() else zipfile.ZIP_DEFLATED)
    print(f'{out}: {len(files)} entries, changed from the stock package:')
    for name in changed:
        print(f'  {name}')


if __name__ == '__main__':
    if len(sys.argv) != 4:
        sys.exit(__doc__ or 'usage: build-viewer-package.py <stock zip> <repository root> <output zip>')
    main(*sys.argv[1:])
