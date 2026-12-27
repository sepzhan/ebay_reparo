<%@page import="java.util.Map" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.index.Task" %>
<%@page import="com.ebay.cloud.reparo.index.Index" %>
<%@page import="com.ebay.cloud.reparo.index.SearchIndex" %>
<%@page import="com.ebay.cloud.reparo.index.TicketIndex" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@include file="nav.jsp"%>
<div id="page">
<h2>Typeahead and Ticket Indexes</h2>
<%
    IndexManager indexManager = IndexManager.getInstance();
    String user = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
    String pause = request.getParameter("pause");
    if (pause != null) {
        if ("true".equals(pause))
            indexManager.setPaused(true, user);
        else if ("false".equals(pause))
            indexManager.setPaused(false, user);
    }
    String deploy = request.getParameter("deploy");
    if (deploy != null) {
        out.write("<div class='alert alert-success'>Deployed index " + deploy + " to all peers.</div>");
        indexManager.deployIndex(indexManager.getMaster(), deploy,request);
    }
    String sync = request.getParameter("sync");
    if (sync != null) {
        if (!indexManager.syncAll(request)) {
            out.write("<div class='alert alert-error'>Failed to sync all indexes from production.</div>");
        } else {
            out.write("<div class='alert alert-success'>Synced indexes from production.</div>");
        }
    }
    String push = request.getParameter("push");
    if (push != null) {
        if (!indexManager.push()) {
            out.write("<div class='alert alert-error'>Failed to push all indexes to production.</div>");
        } else {
            out.write("<div class='alert alert-success'>Pushed indexes to production.</div>");
        }
    }
    String cancel = request.getParameter("cancel");
    if (cancel != null) {
        Task task = indexManager.getTask(cancel);
        if (task != null) {
            task.cancel();
            out.write("<div class='alert alert-notify'>Cancelled index " + cancel + " rebuild.</div>");
        }
    }
    String run = request.getParameter("run");
    if (run != null) {
        Task task = indexManager.getTask(run);
        if (task != null) {
            task.execute((Runnable)task, true);
            out.write("<div class='alert alert-success'>Kicked off index " + run + " rebuild and deploy.</div>");
        }
    }
    String reload = request.getParameter("reload");
    if (reload != null) {
        indexManager.reloadIndex(indexManager.getMaster(), reload);
        out.write("<div class='alert alert-success'>Reloaded index " + reload + ".</div>");
    }
%>
<% if (indexManager.isPaused()) { %>
    <span class="alert-warning"><b>INDEXER IS PAUSED!</b></span> &nbsp;
    <a class="btn btn-success btn-mini" href="indexes.jsp?pause=false" onclick='return confirm("Mark Indexer up?")'>Enable Indexing</a><br/>
<% } else { %>
    <span class="alert-success"><b>Indexer is Active</b></span> &nbsp;
    <a class="btn btn-warning btn-mini" href="indexes.jsp?pause=true" onclick='return confirm("Mark indexer down?")'>Stop Indexing</a><br/>
<% } %>
<% if (!PaasContext.isProduction() && !PaasContext.isPaypal()) { %>
    <br/><a class="btn btn-info" href="indexes.jsp?sync=true" onclick='return confirm("Download all production indexes and replace local data?")'>Sync Production Indexes</a><br/>
<% } %>
<% if (PaasContext.isPaypal() && !"eBay".equals(indexManager.getMaster())) { %>
    <br/><a class="btn btn-info" href="indexes.jsp?push=true" onclick='return confirm("Push all indexes to production from source <%=indexManager.getMaster()%>?")'>Push <%=indexManager.getMaster()%> Indexes to Production</a><br/>
<% } %>
<br/>
<br/>
<table border=0 cellpadding=2 cellspacing=2>
<tr><td width=10%><b>Index</b></td>
<td align=center width=10%><b>Status</b></td>
<td align=center width=10%><b>Actions</b></td>
<td width=70%><b>Details</b></td></tr>
<%
    for (String iname : IndexManager.INDEXES) {
        Task itask = indexManager.getTask(iname);
        Index index = indexManager.getIndex(indexManager.getMaster(), iname);
        if (itask == null) {
            continue;
        }
%>
        <tr><td colspan=4><hr/></td></tr>
        <tr valign=top><td><b><%=itask.getName()%></b></td>
        <td align=center class="<%=itask.getInfo()%>"><%=itask.getInfo()%></td>
        <td nowrap>
            <% if (itask.isRunning()) { %>
                <a class="btn btn-mini btn-danger" href="indexes.jsp?cancel=<%=itask.getName()%>">cancel</a>
            <% } else { %>
                <a class="btn btn-mini btn-info" onclick="return confirm('Kick off reindex?')" href="indexes.jsp?run=<%=itask.getName()%>">reindex</a>
                <a class="btn btn-mini btn-info" onclick="return confirm('Reload this index?')" href="indexes.jsp?reload=<%=itask.getName()%>">reload</a>
            <% } %>
        <% if (index != null) { %>
            <br/><br/>
            <a class="btn btn-mini btn-info" onclick="return confirm('Deploy index to all peers in cluster?')" href="indexes.jsp?deploy=<%=itask.getName()%>">deploy</a>
            <a class="btn btn-mini btn-info" onclick="return confirm('Download compressed index file?')" href="/DownloadIndex?source=<%=PaasContext.getProperty("indexer.master", "eBay")%>&index=<%=itask.getName()%>">download</a>
        <% } %>
        </td><td><%=itask.getDescription()%><br/>
        <% if (index != null) { %>
            <span class='alert-success'>Loaded: <%=index.numNodes()%></span><br/>
            Last Indexed: <%=DateUtil.format(index.getIndexTime())%></span><br/>
        <% } else { %>
            <span class='alert-error'>No Index/Not Loaded</span><br/>
        <% } %>
        <small>
        <% if (itask.hasRun()) { %>
            <% if (itask.getStartTime() != null) { %>
                Started: <%=itask.getStartTime()%><br/>
            <% } %>
            <% if (itask.getCompletedTime() != null) { %>
                Completed: <%=itask.getCompletedTime()%><br/>
            <% } %>
            <% if (itask.getCancelledTime() != null) { %>
                Cancelled: <%=itask.getCancelledTime()%><br/>
            <% } %>
            <% if (itask.getDuration() > 0) { %>
                Duration: <%=DateUtil.duration(itask.getDuration())%> sec<br/>
            <% } %>
        <% } %>
        <% if (!StringUtils.isBlank(itask.getStatus())) { %>
            <pre><%=itask.getStatus()%></pre>
        <% } %>
        </small>
        </td></tr>
<%
    }
%>
</table>
<br/><hr/>
<form action="/UploadIndex?source=<%=PaasContext.getProperty("indexer.master", "eBay")%>&index=Typeahead" method="post" enctype="multipart/form-data">
    <input class="btn btn-mini btn-info" type="submit" value="Upload Typeahead.gz"/>
    <input type="file" name="file" />
</form>
<br/>
<form action="/UploadIndex?source=<%=PaasContext.getProperty("indexer.master", "eBay")%>&index=Breakfix" method="post" enctype="multipart/form-data">
    <input class="btn btn-mini btn-info" type="submit" value="Upload Breakfix.gz"/>
    <input type="file" name="file" />
</form>
<br/>
<form action="/UploadIndex?source=<%=PaasContext.getProperty("indexer.master", "eBay")%>&index=Discovery" method="post" enctype="multipart/form-data">
    <input class="btn btn-mini btn-info" type="submit" value="Upload Discovery.gz"/>
    <input type="file" name="file" />
</form>
<hr/>
</div>
<%@include file="footer.jsp"%>
