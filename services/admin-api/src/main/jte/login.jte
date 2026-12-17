@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.LoginView
@param LayoutContext layout
@param LoginView login
@template.layout.bare(layout = layout, title = layout.t("login.title"), content = @`
<section class="panel" aria-labelledby="login-title">
    <div class="panel__header"><span class="panel__label">${layout.t("login.label")}</span></div>
    <h1 class="page-title" id="login-title">${layout.t("login.title")}</h1>
    @if(login.locked())
    <p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${layout.t("login.locked")}</p>
    @elseif(login.error())
    <p class="field__error" role="alert"><span aria-hidden="true">✗ </span>${layout.t("login.error")}</p>
    @elseif(login.expired())
    <p class="text-help" role="status"><span aria-hidden="true">⚠ </span>${layout.t("login.expired")}</p>
    @elseif(login.logout())
    <p class="text-help" role="status"><span aria-hidden="true">✓ </span>${layout.t("login.logout")}</p>
    @endif
    <form method="post" action="/login" class="grid gap-4">
        @if(layout.csrf().isPresent())
        <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
        @endif
        <div class="field">
            <label class="field__label" for="username">${layout.t("login.username")}</label>
            <input class="field__input" id="username" name="username" type="text" autocomplete="username"
                   autocapitalize="none" spellcheck="false" required maxlength="64" autofocus>
        </div>
        <div class="field">
            <label class="field__label" for="password">${layout.t("login.password")}</label>
            <input class="field__input" id="password" name="password" type="password"
                   autocomplete="current-password" required maxlength="256">
        </div>
        <button class="btn" type="submit">${layout.t("login.submit")}</button>
    </form>
    <p class="text-help">${layout.t("login.accounts")}</p>
</section>
`)
