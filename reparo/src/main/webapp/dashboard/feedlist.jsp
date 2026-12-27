<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="feedlist" />
</jsp:include>
<%
int skip = 0;
int limit = 50;
String skipstr = request.getParameter("skip");
if (!StringUtils.isBlank(skipstr)) {
    try {
        skip = Integer.parseInt(skipstr);
    } catch (Exception nfe) {
        //ignore
    }
}
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
String filters = null;
if (it != null) {
    filters = it.getFilter();
}
if (StringUtils.isBlank(filters)) {
    filters = "";
}
%>
<div class="resultdata">
    <div class="row">
<%
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>There are no messages associated with your activity filters.</b>
<% 
} else { 
    int total = skip + result.getResult().size();
    boolean more = (total < it.getResult().getTotalNum());
%>
    <span class="span9">
    <table id="sTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>Date</th><th>Message</th></tr></thead><tbody>
    <% for (Entity entity : result.getResult()) { %>
        <tr><td nowrap width="10%"><small><%=entity.get("date")%></small></td>
        <td><%=MessagingUtil.format(entity.get("message"))%></td></tr>
    <% } %>
    </tbody>
    </table>
    <% if (total > 0) { %>
        <small>Showing <%=Integer.toString(skip + 1)%> to <%=Integer.toString(total)%></small>
    <% } %>
    <% if (more) { %>
        &nbsp; &nbsp;
        <small><a href="/reparo/messaging/feedlist?skip=<%=Integer.toString(skip + limit)%>">More Activity...</a></small>
    <% } %>
    </span>

<% } %>
    <span class="span3" style="float:right">
        <b>Activity Filters</b> &nbsp; <a title="Add custom filter" href="#addfilter" data-toggle="modal"><small><i class="icon-edit"></i>add</small></a><br/>
        <% if (!StringUtils.isBlank(filters)) { %>
            <% for (String filter : filters.split("[\\s,]+")) { %>
                <script type="text/javascript">
                document.write(writeFeedBox("<%=filter%>", true)); 
                </script>
                <small><%=filter%></small><br/>
            <% } %>
            <br/><a type="application/rss+xml" href="/reparo/messaging/rss/<%=ServletUtils.urlEncode(filters)%>">RSS feed</a>
        <% } %>
    </div>
    <div class="modal fade hide" id="addfilter">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Add Custom Filter</h3>
        Customize "My Activity" by searching for messages containing a term.
        </div>
        <div class="modal-body">
        <form id="fl-form" onsubmit="addFilter();return false;">
        <input id="fl-filter" type="text" class="input-large" maxlength="40" name="filter" value="" placeholder="i.e. cassini">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="addFilter()">Add</a>
        </div>
    </div>
    <script type="text/javascript">
        function addFilter() {
            $('#addfilter').modal('hide');
            if (addCustomFeed($('#fl-filter').val())) {
                handleSuccess("Custom filter added, refresh page to view activity.");
                document.location = "/reparo/messaging/feedlist";
            } else {
                handleError("Custom filter could not be added.");
            }
        }
    </script>
</div>
<%@include file="../apifooter.jsp"%>
