@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.samples.ImportView
@import detector.admin.application.port.Upload
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param ImportView importView
<section id="sample-import" class="grid gap-6" aria-labelledby="sample-import-title">
    <form class="panel grid gap-4" method="post" action="/admin/samples/import" enctype="multipart/form-data"
          hx-post="/admin/samples/import" hx-encoding="multipart/form-data" hx-target="#sample-import"
          hx-swap="outerHTML" hx-disabled-elt="find button[type=submit]">
        <h2 class="section-title" id="sample-import-title">${layout.t("samples.import.file")}</h2>
        @if(layout.csrf().isPresent())
        <input type="hidden" name="${layout.csrf().get().parameterName()}" value="${layout.csrf().get().token()}">
        @endif
        <div class="field">
            <label class="field__label" for="sample-import-file">${layout.t("samples.import.fileLabel")}</label>
            <input class="field__input" id="sample-import-file" name="file" type="file" required
                   accept=".jsonl,.ndjson,application/x-ndjson,application/jsonl"
                   aria-invalid="${importView.fileError() != null ? "true" : null}"
                   aria-describedby="sample-import-hint${importView.fileError() != null ? " sample-import-error" : ""}">
            <p class="field__hint" id="sample-import-hint">${layout.t("samples.import.hint", integer(Upload.MAX_BYTES), Upload.MAX_RECORDS)}</p>
            @if(importView.fileError() != null)
            <p class="field__error" id="sample-import-error"><span aria-hidden="true">✗ </span>${importView.fileError()}</p>
            @endif
        </div>
        <pre class="text-sm whitespace-pre-wrap break-words"><code>${layout.t("samples.import.example")}</code></pre>
        <button class="btn" type="submit">${layout.t("samples.import.submit")}</button>
    </form>

    @if(importView.report() != null)
    !{var r = importView.report();}
    <div class="panel grid grid-cols-1 gap-4" role="region" aria-labelledby="sample-import-report-title" tabindex="0">
        <h2 class="section-title" id="sample-import-report-title">${layout.t("samples.import.report", r.filename())}</h2>
        <p role="status">${layout.t("samples.import.summary", integer(r.records()), integer(r.createdIds().size()), integer(r.issues().size()))}</p>
        @if(!r.createdIds().isEmpty())
        <p class="text-sm">${layout.t("samples.import.created")}
            @for(var id : r.createdIds())<a href="/admin/samples/${id}">#${id}</a> @endfor</p>
        @endif
        @if(!importView.issues().isEmpty())
        <table class="table">
            <caption>${layout.t("samples.import.issues")}</caption>
            <thead>
            <tr>
                <th scope="col" class="table__num">${layout.t("samples.import.col.record")}</th>
                <th scope="col">${layout.t("samples.import.col.field")}</th>
                <th scope="col">${layout.t("samples.import.col.reason")}</th>
                <th scope="col">${layout.t("samples.import.col.existing")}</th>
            </tr>
            </thead>
            <tbody>
            @for(var i : importView.issues())
            <tr data-issue-code="${i.code()}">
                <th scope="row" class="table__num">${i.record()}</th>
                <td>${i.field()}</td>
                <td><span aria-hidden="true">${i.testSet() ? "⚠ " : "✗ "}</span>${i.message()}</td>
                <td>@if(i.existingHref() != null)<a href="${i.existingHref()}">${layout.t("samples.import.openExisting")}</a>@else—@endif</td>
            </tr>
            @endfor
            </tbody>
        </table>
        @endif
    </div>
    @endif
</section>
