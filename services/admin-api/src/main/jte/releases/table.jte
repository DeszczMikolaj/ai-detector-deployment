@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.release.ReleaseRowView
@import detector.admin.application.view.ReleaseStatus
@import java.util.List
@param LayoutContext layout
@param List<ReleaseRowView> rows
!{var polling = rows.stream().anyMatch(ReleaseRowView::running);}
<section id="releases" class="panel grid gap-4" aria-labelledby="releases-title"
         hx-get="${polling ? "/admin/releases/fragments/table" : null}"
         hx-trigger="${polling ? "every 3s" : null}"
         hx-target="${polling ? "this" : null}"
         hx-swap="${polling ? "outerHTML" : null}">
    <div class="panel__header"><span class="panel__label">${layout.t("releases.history.label")}</span></div>
    <h2 class="section-title" id="releases-title">${layout.t("releases.history.title")}</h2>
    @if(rows.isEmpty())
    <p class="text-help">${layout.t("releases.history.empty")}</p>
    @else
    <table class="table">
        <thead>
        <tr>
            <th scope="col" class="table__num">${layout.t("releases.col.id")}</th>
            <th scope="col">${layout.t("releases.col.kind")}</th>
            <th scope="col">${layout.t("releases.col.status")}</th>
            <th scope="col" class="table__num">${layout.t("releases.col.alias")}</th>
            <th scope="col">${layout.t("releases.col.actor")}</th>
            <th scope="col">${layout.t("releases.col.started")}</th>
            <th scope="col">${layout.t("releases.col.finished")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var r : rows)
        <tr data-status="${r.row().status().name()}">
            <td class="table__num">${r.row().id()}</td>
            <td>${layout.t("releases.kind." + r.row().kind().name())}@if(r.row().imageTag() != null) <code>${r.row().imageTag()}</code>@endif</td>
            <td>
                @if(r.row().status() == ReleaseStatus.RUNNING)
                <span class="badge badge--running"><span class="badge__symbol" aria-hidden="true">●</span>${layout.t("releases.status.RUNNING")}</span>
                @elseif(r.row().status() == ReleaseStatus.SUCCEEDED)
                <span class="badge badge--ok"><span class="badge__symbol" aria-hidden="true">✓</span>${layout.t("releases.status.SUCCEEDED")}</span>
                @else
                <span class="badge badge--danger"><span class="badge__symbol" aria-hidden="true">✗</span>${layout.t("releases.status.FAILED")}</span>
                <p class="text-help">${r.row().error()}</p>
                @endif
            </td>
            <td class="table__num">${r.change() != null ? r.change() : "—"}</td>
            <td>${r.row().actor()}</td>
            <td><time datetime="${r.startedIso()}">${r.started()}</time></td>
            <td>${r.finished() != null ? r.finished() : "—"}</td>
        </tr>
        @endfor
        </tbody>
    </table>
    @endif
</section>
