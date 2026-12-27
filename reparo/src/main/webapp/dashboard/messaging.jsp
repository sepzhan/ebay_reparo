<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingManager" %>
<%@page import="com.ebay.cloud.reparo.messaging.MessagingUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="messaging" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2063135,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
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
    filters = "*";
}
String cfilter = filters.startsWith("#") ? filters.substring(1) : filters;
%>
<div class="resultdata">
    <div class="well" style="padding:8px; margin-bottom:8px;">
        <input type="text" id="activitysearch" class="input-xxlarge"/>
        <div class="input-prepend">
            <span class="add-on"><i class="icon-search"></i></span><input class="btn" style="display:inline;" type="submit" id="searchActivity" value="Activity Search"/>
        </div>
	</div>
    <div class="subnav">
    <ul class="nav nav-pills">
        <li <%=("*".equals(filters) ? "class=\"active\"" : "")%>><a href="/reparo/messaging/find/*">recent</a></li>
        <% for (MessagingManager.CATEGORY cat : MessagingManager.CATEGORY.values()) { %>
            <li <%=(cat.toString().equals(cfilter) ? "class=\"active\"" : "")%>><a href="/reparo/messaging/find/<%=ServletUtils.urlEncode("#" + cat.toString())%>">#<%=cat.toString()%></a></li>
        <% } %>
        <li style="float:right">
        <a type="application/rss+xml" href="/reparo/messaging/rss/<%=ServletUtils.urlEncode(filters)%>">RSS feed</a></li>
        <li style="float:right">
        <a href="#" id="rssPop" rel="popover" data-placement="left" data-style="primary" data-content="If you do not already have an RSS reader, we encourage you to download and install Vienna (www.vienna-rss.org).  You can setup subscriptions to monitor changes to systems or services you care about.  For example, to watch for any activity on reparo-app with the RSS feed, add the subscription: /reparo/messaging/rss/reparo-app &nbsp; &nbsp; To watch all activity on Cassini and Voyager servers, you can use the feed: /reparo/messaging/rss/cassini%20voyager" data-original-title="RSS Feeds"><i class="icon-question-sign"></i></a></li>
    </ul>
    </div>
</div>
<%
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    <b>No messages found.</b>
<% 
} else { 
    int total = skip + result.getResult().size();
    boolean more = (total < it.getResult().getTotalNum());
%>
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
        <small><a href="/reparo/messaging/find/<%=ServletUtils.urlEncode(filters)%>?skip=<%=Integer.toString(skip + limit)%>">More Activity...</a></small>
    <% } %>

<% } %>
<script type="text/javascript">
<% if (!"*".equals(filters)) { %>
    $("#activitysearch").val('<%=filters%>');
<% } %>
$("#dTable").tablesorter({sortList: [[5,1]]});
$("#searchActivity").click(function(){
    var activitysearch = $("#activitysearch").val();
    if (activitysearch != '' && activitysearch != null) {
        window.location.href = '/reparo/messaging/find/'+encodeURIComponent(activitysearch);
    }
});
</script>
<%@include file="../apifooter.jsp"%>
