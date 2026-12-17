@import detector.admin.web.ui.LayoutContext
@import gg.jte.Content
@param LayoutContext layout
@param String title
@param Content content
<!DOCTYPE html>
<html lang="pl">
<head>
@template.layout.head(layout = layout, title = title)
</head>
<body>
<header class="flex flex-wrap items-center gap-4 border-b border-line-1 px-6 py-3">
    <p class="micro-label">${layout.t("app.name")}</p>
    <span class="badge badge--env" title="${layout.t("layout.environment")}">${layout.environmentLabel()}</span>
</header>
<main id="main" class="mx-auto max-w-[28rem] px-6 py-12">
${content}
</main>
</body>
</html>
