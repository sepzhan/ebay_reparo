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
			<i class="icon-wrench"></i> Reschedule Maintenance
		</div>
		<%
        EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		%>

			<div class="box-table">
				<div class="content-inner">

					<span style="float: right"> <a
						href="/dashboard/maf/index.jsp">MAF</a> &nbsp;
					</span>

					<form method="POST" action="/reparo/maf/rescheduleperipheral" onsubmit="return validateForm()">

						<%
						Entity metaData = result.getMetadata();
						String mainttype = metaData.get("mainttype");
						String source = metaData.get("source"); 
						String target = metaData.get("target");
						%>
						
						<input id="mainttype" type="hidden" name="mainttype" value="<%=mainttype%>">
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
				<% 
				Entity fresult = result.getSingle();
				List<Entity> zhosts = fresult.getChildren("zoomHealthResult");
				List<Entity> shosts = fresult.getChildren("storageHealthResult");
				List<Entity> hhosts = fresult.getChildren("hadoopHealthResult");
				List<Entity> chosts = fresult.getChildren("cassiniHealthResult");
				List<Entity> c3hosts = fresult.getChildren("c3HealthResult");
				List<Entity> thosts = fresult.getChildren("tessHealthResult");
				
				if (zhosts != null && zhosts.size() > 0) { %>
					<h4><%=fresult.get("zoomHealthMessage")%></h4>
					<br>
					<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Salt Status</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : zhosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
									<% if (StringUtils.equalsIgnoreCase(host.get("salt_status"), "offline") || 
										StringUtils.equalsIgnoreCase(host.get("salt_status"), "cmd-failure")) { %>
										<td><font color="red"><%=host.get("salt_status")%></font></td>
									<% } else { %>
										<td><%=host.get("salt_status")%></td>
									<% } %>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (shosts != null && shosts.size() > 0) { %>
					<h4><%=fresult.get("storageHealthMessage")%></h4>
					<br>
					<table id="table6" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Storage Type</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : shosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
									<td><%=host.get("storage_type")%></td>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (hhosts != null && hhosts.size() > 0) { %>
					<h4><%=fresult.get("hadoopHealthMessage")%></h4>
					<br>
					<table id="table2" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : hhosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (c3hosts != null && c3hosts.size() > 0) { %>
					<h4><%=fresult.get("c3HealthMessage")%></h4>
					<br>
					<table id="table3" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Salt Status</th>
								<th>App Status</th>
								<th>Unhealthy Pools</th>
								<th>Advance Notice</th>
								<th>Comments</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : c3hosts) {  %>
								<tr>
									<td><%=host.get("assetid")%></td>
									<td><%=host.get("hostname")%></td>
									<td><%=host.get("rr")%></td>
									<td><%=host.get("ping_status")%></td>
									<td><%=host.get("lom_status")%></td>
									<% if (StringUtils.equalsIgnoreCase(host.get("salt_status"), "offline") || 
										StringUtils.equalsIgnoreCase(host.get("salt_status"), "cmd-failure")) { %>
										<td><font color="red"><%=host.get("salt_status")%></font></td>
									<% } else { %>
										<td><%=host.get("salt_status")%></td>
									<% } %>
									<% if (StringUtils.equalsIgnoreCase(host.get("app_status"), "unhealthy")) { %>
										<td><font color="red"><%=host.get("app_status")%></font></td>
									<% } else { %>
										<td><%=host.get("app_status")%></td>
									<% } %>
									<td><%=host.get("unhealthy_apps")%></td>
									<td><%=host.get("advance_notice")%></td>
									<td><%=host.get("comment")%></td>
								</tr>
							<% } %>
						</tbody>
					</table>
				<% } %>
				
				<% if (chosts != null && chosts.size() > 0) { %>
					<h4><%=fresult.get("cassiniHealthMessage")%></h4>
					<br>
					<table id="table4" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Hostname</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Column</th>
								<th>Pool</th>
								<th>Vcluster</th>
								<th>Health Status</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : chosts) {  %>
							<tr>
								<td><%=host.get("assetid")%></td>
								<td><%=host.get("hostname")%></td>
								<td><%=host.get("rr")%></td>
								<td><%=host.get("ping_status")%></td>
								<td><%=host.get("lom_status")%></td>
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
				<% } %>
				
				<% if (thosts != null && thosts.size() > 0) { %>
					<h4><%=fresult.get("tessHealthMessage")%></h4>
					<br>
					<table id="table5" class="tablesorter table table-bordered table-striped table-condensed">
						<thead>
							<tr>
								<th>Asset</th>
								<th>Fqdn</th>
								<th>Reserved Resource</th>
								<th>Ping Status</th>
								<th>Lom Status</th>
								<th>Fault Domain</th>
								<th>Tess Cluster</th>
								<th>Dedicated</th>
								<th>Pool</th>
								<th>Role</th>
								<th>Comments</th>
							</tr>
						</thead>
						<tbody>
							<% for (Entity host : thosts) { %>
							<tr>
								<td><%=host.get("assetid")%></td>
								<td><%=host.get("fqdn")%></td>
								<td><%=host.get("rr")%></td>
								<td><%=host.get("ping_status")%></td>
								<td><%=host.get("lom_status")%></td>
								<td><%=host.get("faultdomain")%></td>
								<td><%=host.get("cluster")%></td>
								<td><%=host.get("dedicated")%></td>
								<td><%=host.get("nodepool")%></td>
								<td><%=host.get("role")%></td>
								<td><%=host.get("comments")%></td>
							</tr>
							<% } %>
						</tbody>
					</table> 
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