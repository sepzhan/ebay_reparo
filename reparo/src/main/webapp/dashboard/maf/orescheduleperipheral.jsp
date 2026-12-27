<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil"%>
<%@page import="com.ebay.cloud.reparo.jobs.bmmaintenance.MafDao"%>
<%@page import="java.util.Calendar" %>
<%@page import="java.text.SimpleDateFormat" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="peripheralmaintenance" />
</jsp:include>
<div class="resultdata">
	<div class="span11" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-wrench"></i> Reschedule Peripheral Maintenance
		</div>
		<%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>

			<div class="box-table">
				<div class="content-inner">

					<span style="float: right"> <a
						href="/dashboard/maf/index.jsp">MAF</a> &nbsp;/&nbsp; <a
						href="/dashboard/maf/validateperipheraltarget.jsp">Peripheral</a>
					</span>

					<form method="POST" action="/reparo/maf/rescheduleperipheral" onsubmit="return validateForm()">

						<%
						Entity metaData = result.getMetadata(); 
						String source = metaData.get("source"); 
						String target = metaData.get("target");
						%>
						
						<input id="source" type="hidden" name="source" value="<%=source%>">
						<input id="target" type="hidden" name="target" value="<%=target%>">
						
						<br />
						<font color="red"> Warning! </font> There is an active maintenance for <%=source%> <%=target%>.
						<br /> <br />
						In case some of the assets were canceled or failed you can reschedule them now.
									        
			        		<br /> <br />
			        		<input class="btn btn-primary" style="position: relative; top: 10px; width: 180px" type="submit" value="Reschedule">
						
					</form>
				</div>
			</div> 
			<% if (result != null) {
				int status = it.getStatus().getStatusCode(); 
				String msg = it.getStatus().getMessage(); %> <br>
				<h4><%=msg%></h4> 
				<br> 
				<% if (StringUtils.contains(msg, "health")) {
					List<Entity> hosts = result.getResult();
					if (hosts != null && hosts.size() > 0) { %> 
						<% if (StringUtils.contains(msg, "Cassini health")) { %>
							<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
							<thead>
								<tr>
									<th>Asset</th>
									<th>Hostname</th>
									<th>Ping Status</th>
									<th>Column</th>
									<th>Pool</th>
									<th>Vcluster</th>
									<th>Health Status</th>
								</tr>
							</thead>
							<tbody>
								<% for (Entity host : hosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("column")%></td>
									<td><%=host.get("pool")%></td>
									<td><%=host.get("vcluster")%></td>
									<% if (StringUtils.contains(host.get("health_status"), "unhealthy") || StringUtils.contains(host.get("health_status"), "not")) { %>
									<td><font color="red"><%=host.get("health_status")%></font></td>
									<% } else { %>
									<td><%=host.get("health_status")%></td>
									<% } %>
								</tr>
								<% } %>
							</tbody>
						</table> 
						<% } else if (StringUtils.contains(msg, "Tess health")) { %>
							<table id="table2" class="tablesorter table table-bordered table-striped table-condensed">
								<thead>
									<tr>
										<th>Asset</th>
										<th>Fqdn</th>
										<th>Fault Domain</th>
										<th>Pool</th>
										<th>Role</th>
										<th>Comments</th>
									</tr>
								</thead>
								<tbody>
									<% for (Entity host : hosts) { %>
									<tr>
										<td><%=host.get("assetid")%></td>
										<td><%=host.get("fqdn")%></td>
										<td><%=host.get("faultdomain")%></td>
										<td><%=host.get("nodepool")%></td>
										<td><%=host.get("role")%></td>
										<td><%=host.get("comments")%></td>
									</tr>
									<% } %>
								</tbody>
							</table> 
						<% } else { %>
							<table id="table3" class="tablesorter table table-bordered table-striped table-condensed">
								<thead>
									<tr>
										<th>Asset</th>
										<th>Hostname</th>
										<th>Ping Status</th>
										<th>Salt Status</th>
										<% if (StringUtils.contains(msg, "C3 health")) { %>
										<th>App Status</th>
										<th>Unhealthy Pools</th>
										<th>Advance Notice</th>
										<th>Comments</th>
										<% } %>
									</tr>
								</thead>
								<tbody>
									<% for (Entity host : hosts) {  %>
									<tr>
										<td><%=host.get("assetid")%></td>
										<td><%=host.get("hostname")%></td>
										<td><%=host.get("ping_status")%></td>
										<% if (StringUtils.equalsIgnoreCase(host.get("salt_status"), "offline") || 
											StringUtils.equalsIgnoreCase(host.get("salt_status"), "cmd-failure")) { %>
										<td><font color="red"><%=host.get("salt_status")%></font></td>
										<% } else { %>
										<td><%=host.get("salt_status")%></td>
										<% } %>
										<% if (StringUtils.contains(msg, "C3 health")) { %>
										<% if (StringUtils.equalsIgnoreCase(host.get("app_status"), "unhealthy")) { %>
										<td><font color="red"><%=host.get("app_status")%></font></td>
										<% } else { %>
										<td><%=host.get("app_status")%></td>
										<% } %>
										<td><%=host.get("unhealthy_apps")%></td>
										<td><%=host.get("advance_notice")%></td>
										<td><%=host.get("comment")%></td>
										<% } %>
									</tr>
									<% } %>
								</tbody>
							</table> 
						<% } %> 
					<% } %> 
				<% } %> 
			<% } %>
		
	</div>
</div>

<script type="text/javascript">
	
	function validateForm() {		
		return true;
	}
	
</script>
<%@include file="../../apifooter.jsp"%>