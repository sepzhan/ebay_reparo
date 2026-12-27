<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="java.net.URLDecoder"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
	<div class="span11 box" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> Close Jira Tickets
		</div>
		<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

	%>	<div class="box-table">
			<div class="content-inner">
				Please provide jira ticket IDs as input. This tool resolves and
				closes all the tickets entered. <br />
				<br />
				<form method="POST" action="/reparo/tickets/closejira"
					onsubmit="if($('#tickets').val() == '') {alert('Please enter one or more ticket IDs');return false}">
					<table border=0 cellpadding=2 cellspacing=2>
						<tr valign=top>
							<td><b>Ticket IDs</b><br />
							</td>
							<td><textarea name="JiraIDs" class="span11" rows="18"
									required style="width: 500px;"></textarea></td>
						</tr>
						<tr valign=top>
							<td><b>Comment</b>
							</td>
							<td><input type="text" name="inputComment"
								class="input-xxlarge"
								style="position: relative; top: 5px; width: 400px; border: 1px solid #ccc" />
							</td>
						</tr>
					</table>
					<input class="btn btn-primary"
						style="position: relative; top: 10px; width: 180px" type="submit"
						value="Close Tickets">
				</form>
				<br />

			</div>
		</div>
		<%  if (result != null) {
			String label = it.getLabel();
			int status = it.getStatus().getStatusCode();
			if(status == 200){
				Entity ticketMessage = result.getSingle();
		%>
				<input type="hidden" name="ticketSuccess" id="ticketSuccess" value=<%=ticketMessage.get("success")%> />
				<input type="hidden" name="ticketFail" id="ticketFail" value=<%=ticketMessage.get("failed")%> />
				<input type="hidden" name="failedticketids" id="failedticketids" value=<%=ticketMessage.get("failedTickets")%> />
			<%} else {
				String msg = "Failure";%>
				<input type="hidden" name="ticket" id="ticket" value=<%=msg%> />
			<%}%>
	
		<%	} %>
	</div>
</div>
<%@include file="../../apifooter.jsp"%>
 <script type="text/javascript">
	$(document).ready(function() {
		var contents = $('#ticket').val();
		var succ = $('#ticketSuccess').val();
		var fail = $('#ticketFail').val();
		var failedids = $('#failedticketids').val();
		if (succ != null && fail != null && fail <= 0) {
			alert('Successfully closed '+succ+' tickets, '+fail+' tickets failed');
		}
		else if (succ != null && fail != null && fail > 0) {
			alert('Succesfully closed '+succ+' tickets, following '+fail+' tickets failed: '+failedids);
		}
	});
</script>
