<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062665,
                '<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>');
        });
//]]>
</script>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No application services associated with environment.
<% } else { %>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Applications</b><br/><div class="btn btn-small disabled"><h4><%=result.getTotalNum()%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th>App</th><th style="width:80px"></th><th>Nugget</th><th>Arch</th><th>Instances</th><th>AppId</th></tr></thead>
    <tbody>
    <% 
    int id = 0;
    for (Entity entity : result.getResult()) { 
        id++;
        pageContext.setAttribute("app", entity);
        pageContext.setAttribute("appid", "app-" + id);
    %>
        <tr valign=top><td nowrap><a href="/reparo/applicationServices/details/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.get("label")%></a>
        <span style="float:right">
        <script type="text/javascript">
        document.write(writeSaveBox("app:<%=entity.get("label")%>"));
        </script></span>
        </td>
        <td><%@include file="helpers/appcog.jsp"%></td>
        <td><%=entity.get(StateConstants.NUGGET)%></td>
        <td><%=entity.get(StateConstants.ARCHITECTURE)%></td>
        <td><a href="/reparo/serviceInstances/<%=ServletUtils.urlEncode(entity.getName())%>"><%=entity.get(StateConstants.SIZE)%></a></td>
        <td><%=entity.get(StateConstants.APP_ID)%></td></tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
<script type="text/javascript">
$("#dTable").tablesorter({sortList: [[0,0]]});
</script>
<%@include file="../apifooter.jsp"%>
