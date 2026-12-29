@import detector.admin.application.view.BatchState
@import detector.admin.web.ui.Badges
@import detector.admin.web.ui.LayoutContext
@import detector.admin.web.runs.JobsView
@import static detector.admin.web.ui.Formats.*
@param LayoutContext layout
@param JobsView view
!{var running = !view.terminal();}
<section id="run-jobs" class="panel grid grid-cols-1 gap-4" aria-labelledby="run-jobs-title" tabindex="0"
         hx-get="${running ? "/admin/runs/" + view.runId() + "/fragments/jobs?v=" + view.version() : null}"
         hx-trigger="${running ? "every 5s" : null}" hx-target="${running ? "this" : null}"
         hx-swap="${running ? "outerHTML" : null}">
    <h2 class="section-title" id="run-jobs-title">${layout.t("runs.jobs.status", layout.stateLabel("run.status.", view.status().name()))}</h2>
    @if(view.retryAvailable())
    <div class="panel panel--emphasis grid gap-2" role="status">
        <p><span aria-hidden="true">✗ </span>${layout.t("runs.jobs.failedChunks")}</p>
        <p><a class="btn" id="retry-chunks" href="/admin/runs/${view.runId()}/chunks/retry/confirm" data-dialog-open="retry-dialog">${layout.t("runs.retry.open")}</a></p>
    </div>
    @endif
    @if(view.jobs().isEmpty())
    <p class="text-help">${layout.t("runs.jobs.none")}</p>
    @else
    <table class="table">
        <caption>${layout.t("runs.jobs.caption", view.jobs().size())}</caption>
        <thead>
        <tr>
            <th scope="col">${layout.t("runs.jobs.col.kind")}</th>
            <th scope="col" class="table__num">${layout.t("runs.jobs.col.chunk")}</th>
            <th scope="col">${layout.t("runs.jobs.col.state")}</th>
            <th scope="col">${layout.t("runs.jobs.col.queue")}</th>
            <th scope="col" class="table__num">${layout.t("runs.jobs.col.attempt")}</th>
            <th scope="col">${layout.t("runs.jobs.col.time")}</th>
            <th scope="col">${layout.t("runs.jobs.col.reason")}</th>
        </tr>
        </thead>
        <tbody>
        @for(var j : view.jobs())
        <tr data-job="${j.awsJobId()}" data-state="${j.state().name()}">
            <th scope="row">${layout.stateLabel("runs.jobs.kind.", j.kind().name())}</th>
            <td class="table__num">@if(j.chunkIndex() != null)${j.chunkIndex() + 1}@if(j.chunkTotal() != null) / ${j.chunkTotal()}@endif@else—@endif</td>
            <td>
                <span class="badge ${Badges.job(j.state())}"><span class="badge__symbol" aria-hidden="true">${layout.stateLabel("runs.jobs.symbol.", j.state().name())}</span>${layout.stateLabel("runs.jobs.state.", j.state().name())}</span>
                @if(j.runnableTooLong())
                <span class="badge badge--warn"><span class="badge__symbol" aria-hidden="true">⚠</span>${layout.t("runs.jobs.tooLong")}</span>
                <span class="text-help">${layout.t("runs.jobs.tooLongHint")}</span>
                @endif
            </td>
            <td>${layout.stateLabel("runs.queue.", j.queue() == null ? "" : j.queue().toUpperCase(java.util.Locale.ROOT))}</td>
            <td class="table__num">${j.attempt()}</td>
            <td>
                @if(j.startedAt() != null)
                <time datetime="${isoDateTime(j.startedAt())}">${dateTime(j.startedAt())}</time>
                @elseif(j.createdAt() != null)
                ${layout.t("runs.jobs.queued")} <time datetime="${isoDateTime(j.createdAt())}">${dateTime(j.createdAt())}</time>
                @else—@endif
                @if(JobsView.worked(j) != null)<span class="text-help">(${duration(JobsView.worked(j))})</span>@endif
            </td>
            <td>@if(j.state() == BatchState.FAILED && j.statusReason() != null)${j.statusReason()}@else—@endif</td>
        </tr>
        @endfor
        </tbody>
    </table>
    @endif
</section>
