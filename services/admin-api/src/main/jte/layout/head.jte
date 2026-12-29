@import detector.admin.web.ui.LayoutContext
@param LayoutContext layout
@param String title
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>${title} · ${layout.t("app.name")}</title>
<meta name="referrer" content="same-origin">
<meta name="htmx-config" content='{"selfRequestsOnly":true,"allowScriptTags":false,"allowEval":false,"includeIndicatorStyles":false,"historyCacheSize":0,"refreshOnHistoryMiss":true,"responseHandling":[{"code":"204","swap":false},{"code":"[23]..","swap":true},{"code":"[45]..","swap":true,"error":true},{"code":"...","swap":false}]}'>
@if(layout.csrf().isPresent())
<meta name="_csrf_header" content="${layout.csrf().get().headerName()}">
<meta name="_csrf" content="${layout.csrf().get().token()}">
@endif
<link rel="preload" href="/assets/fonts/ibm-plex-sans-400.woff2" as="font" type="font/woff2" crossorigin>
<link rel="icon" href="/assets/favicon.svg" type="image/svg+xml">
<link rel="stylesheet" href="/assets/admin.css">
<script src="/assets/htmx-2.0.11.min.js" defer></script>
<script src="/assets/admin.js" defer></script>
