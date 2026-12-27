<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="alerted" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No AutoCapacityJob found.
<% } else { %>
	<div><table class="table table-condensed table-nonfluid"><tbody><tr>
   	<font size="4"><b>AutoCapacityJob Details</b></font>
    </tr></tbody></table>
	<br/>
    <table class="table table-condensed table-nonfluid"><tbody><tr>
    <td style="text-align:center"><b>Target</b><br/><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
    <td style="text-align:center"><b>Owner</b><br/><div class="btn btn-success btn-small" onclick="$.uiTableFilter($('#dTable'), 'ACCEPTED', ['state']);"><h4><%=result.countEntities("state", "ACCEPTED")%></h4></div></td>
    <td style="text-align:center"><b>Status</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'DECLINED', ['state']);"><h4><%=result.countEntities("state", "DECLINED")%></h4></div></td>
    <td style="text-align:center"><b>StartTime</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'DECLINED', ['state']);"><h4><%=result.countEntities("state", "DECLINED")%></h4></div></td>
    <td style="text-align:center"><b>EndTime</b><br/><div class="btn btn-danger btn-small" onclick="$.uiTableFilter($('#dTable'), 'DECLINED', ['state']);"><h4><%=result.countEntities("state", "DECLINED")%></h4></div></td>
    </tr></tbody></table>

    <table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">
    <thead><tr><th nowrap>Target</th>
        <th nowrap>Owner</th><th>Status</th><th>StartTime</th><th>EndTime</th>
    </tr></thead><tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("entity", entity);
    %>
        <tr valign=top><td><a onClick="$('body').addClass('loading');" href="/reparo/jobs/details/<%=entity.get("jobid")%>"><%=StringUtils.defaultString(entity.get("target")) %></a>
           </td>
        <td><%=StringUtils.defaultString(entity.get("owner")) %></td>
        <td nowrap><%=StringUtils.defaultString(entity.get("status")) %></td>
        <td nowrap><%=StringUtils.defaultString(entity.get("starttime")) %></td>
        <td><%=StringUtils.defaultString(entity.get("endtime")) %></td>
        </tr>
    <% } %>
    </tbody></table>
<% } %>
</div>
 <script type="text/javascript">
$("#dTable").tablesorter();
</script> 
<%@include file="../apifooter.jsp"%>
