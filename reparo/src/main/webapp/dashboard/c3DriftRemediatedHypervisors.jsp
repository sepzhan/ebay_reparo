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
    <jsp:param name="header" value="driftRemediatedHypervisors" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No c3 drift remediated hypervisors in db.
<% } else { %>
	 <div class="content-box map-box" style="height:380px !important">
				<div class="content-box-header">
                    C3 Drift remediated Hypervisor Report (Last 30 days)
				</div>
				<% if(PaasContext.getBooleanProperty("hv.drift.graph.enable",true)) { %>
				<div class="row-fluid">
                   <% Chart.chartC3DriftRemediationHypervisor(out, 300); %>
			    </div>
			    <%} %>
	</div>
	<br/><br/><br/>
	<div><table class="table table-condensed table-nonfluid"><tbody><tr>
   	<font size="6"><b>C3 Drift remediated Hypervisor</b> (Since October 15th, 2015)</font>
    </tr></tbody></table>
	<br/>
	<table class="table table-condensed table-nonfluid">
		<tbody>
			<tr>
				<td style="text-align:center"><b>Total Remediated Hypervisors</b><br /><div class="btn btn-small" onclick="$.uiTableFilter($('#dTable'), '');"><h4><%=result.getTotalNum()%></h4></div></td>
			</tr>
		</tbody>		
	</table>

		<table id="dTable" class="tablesorter table table-bordered table-striped table-condensed">

			<thead>
				<tr>
				    <th nowrap>Rack</th>
				    <th nowrap>Asset</th>
					<th nowrap>Hypervisor</th>
					<th nowrap>Drift Type</th>
					<th>Remediated Date</th>
				</tr>
			</thead>

			<tbody>
    <%
    for (Entity entity : result.getResult()) {
        pageContext.setAttribute("entity", entity);
    %>
				<tr valign=top>
				    <td nowrap><%=entity.get(StateConstants.RACKID)%></td>
				    <td nowrap><%=entity.get(StateConstants.ASSETID)%></td>
					<td nowrap><%=entity.get("hypervisor")%></td>
					<td nowrap><%=entity.get("Drift Type")%></td>
					<td nowrap><%=entity.get("Date")%></td>
				</tr>
				<% } %>
    </tbody></table>
<% } %>
</div>
 <script type="text/javascript">
$("#dTable").tablesorter();
</script> 
<%@include file="../apifooter.jsp"%>
