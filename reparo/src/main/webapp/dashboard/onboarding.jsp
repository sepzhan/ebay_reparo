<%@page import="java.util.*"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.index.IndexManager" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="onboarding" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2063135,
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
    No index data found; service needs to sync indexes.
<% } else { 
    Entity entity = result.getSingle();
    EntityResult tickets = IndexManager.getInstance().tickets(PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE)), "Bootstrap Request", false);
%>
<div class="container">
	<div class="row">
		<div class="span12">
			<div class="content-box" style="height: 440px">
					<div class="content-box-header">
						Onboarding Overview
                        <span style="float:right;font-size:.8em">
                        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
                        </span>
					</div>
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-wrench"></i>
									Unbootstrapped
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("totalAssets") %></div>
												<p>Stratus Assets</p>
											</div>
											<div class="right"><div><%=entity.get("unbootstrapped") %></div>
												<p>Unbootstrapped Assets</p>
											</div>
                                        </div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/OnProbation"><span class="badge badge-info"><%=entity.get("onprobation")%></span> OnProbation</a><br/>
                                            <a href="/reparo/search/assets/Unbootstrapped"><span class="badge"><%=entity.get("bootstrapping")%></span> Bootstrapping</a><br/>
                                        </span>
										<% 
											float unbootPercentage = Float.parseFloat(entity.get("unbootstrappedPercentage"));
											String unbootPerc = "";
											if (unbootPercentage > 0) {
											    unbootPerc = String.format("%.1f", unbootPercentage) ;
											}
											String unbootColor = "red";
											String unbootColorCode = "#ff0000";
											if (unbootPercentage <= .5) {
											    unbootColor = "green";
											    unbootColorCode = "#66CC66";
											} else if (unbootPercentage > .5 && unbootPercentage <= 1) {
											    unbootColor = "orange";
											    unbootColorCode = "#F89406";
											}
										%>
                                        <div class="circleStatsItem <%= unbootColor %>" >  
					                          <i>Unbootstrapped</i>
					                          <span class="percent">%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=unbootPerc%>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%=unbootColorCode%>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-tags"></i> 
									Ticketing
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											<div class="left"><div><%=entity.get("unbootstrapped") %></div>
												<p>Unbootstrapped Assets</p>
											</div>
											<div class="right"><div><%=entity.get("uticketed") %></div>
												<p>Ticketed Assets</p>
											</div>
										</div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/Faulty?filter=ticket"><span class="badge badge-warning"><%=entity.get("ujiraTickets")%></span> Jira</a><br/>
                                            <a href="/reparo/search/assets/Faulty?filter=ticket"><span class="badge badge-inverse"><%=entity.get("utraceTickets")%></span> Trace SASRV</a><br/>
                                        </span>
										<% 
											float ticketedPercentage = Float.parseFloat(entity.get("uticketedPercentage"));
											String ticketedColor = "red";
											String ticketedColorCode = "#ff0000";
											if(ticketedPercentage >= 80) {
											    ticketedColor = "green";
											    ticketedColorCode = "#66CC66";
											} else if (ticketedPercentage >= 70 && ticketedPercentage < 80) {
											    ticketedColor = "orange";
											    ticketedColorCode = "#F89406";
											}
										
										%>
										<div class="circleStatsItem <%= ticketedColor %>">
					                          <i>Ticketed</i>
					                          <span class="percent">%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=entity.get("uticketedPercentage") %>"  class="dialTicketed animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= ticketedColorCode %>" data-width="140">
					                          </div>
					                    </div>
									</div>
								</div>
							</div>

						</div>
					</div>
			</div>
        <% 
        if (tickets != null && tickets.getTotalNum() > 0) { 
            int d7total = 0;
            int d30total = 0;
            int dAlltotal = 0;
            int d7duration = 0;
            int d30duration = 0;
            int dAllduration = 0;
            for (Entity ticket : tickets.getResult()) {
                if (!ticket.contains("duration")) {
                    continue;
                }
                try {
                    int days = DateUtil.daysBefore(ticket.get("created"));
                    int duration = Integer.parseInt(ticket.get("duration"));
                    dAlltotal++;
                    dAllduration += duration;
                    if (days <= 7) {
                        d7total++;
                        d7duration += duration;
                    }
                    if (days <= 30) {
                        d30total++;
                        d30duration += duration;
                    }
                } catch (Exception te) {
                    //ignore
                }
            }
        %>
            <br/><h4>Rack Bootstrap Activity</h4>
            <table class="table table-bordered table-condensed">
            <thead><tr><th>Bootstrap Period</th><th>Racks Bootstrapped</th>
                <th>Avg Days</th></tr></thead>
            <tr class="summary"><td><b>Previous 7 days</b></td><td><b><%=d7total%></b></td>
                <td><%=(int)(d7total > 0 ? Math.ceil(d7duration/(float)d7total) : 0)%></td></tr>
            <tr class="summary"><td><b>Previous 30 days</b></td><td><b><%=d30total%></b></td>
                <td><%=(int)(d30total > 0 ? Math.ceil(d30duration/(float)d30total) : 0)%></td></tr>
            <tr class="summary"><td><b>Previous 60 days</b></td><td><b><%=dAlltotal%></b></td>
                <td><%=(int)(dAlltotal > 0 ? Math.ceil(dAllduration/(float)dAlltotal) : 0)%></td></tr>
            </table>

            <table id="tTable" class="tablesorter table table-bordered table-striped table-condensed">
            <thead><tr><th>Date</th><th>Status</th><th>Ticket</th>
            <th>Rack</th><th>Assignee</th><th>Days</th></tr></thead>
            <tbody>
            <% for (Entity ticket : tickets.getResult()) { %>
                <tr><td><%=ticket.get("created")%></td><td>
                <% if ("true".equals(ticket.get("resolved"))) { %>
                    <span class="alert-success">Resolved</span>
                <% } else { %>
                    <span class="alert-info">Open</span>
                <% } %>
                </td>
                <td><a target="_blank" href="<%=PaasContext.getProperty("trace.portal.uri") + "?eid=" + ticket.get("id")%>"><%=ticket.get("id")%></a></td>
                <td><a href="/reparo/racks/<%=ServletUtils.urlEncode(ticket.getName())%>"><%=ticket.getName()%></a></td>
                <td><%=ticket.get("assignee")%></td>
                <td><%=ticket.get("duration")%></td></tr>
            <% } %>
            </tbody></table>
        <% } %>

        <% if (entity.getChildren("ufaultmap") != null) { %>
            <!-- Fault Map Div   -->
            <div class="content-box map-box">
                <div class="content-box-header">
                        Faulty Unbootstrapped Remediation Codes
                </div>
                <div class="mapDiv">
                    <table class="table table-condensed"><tbody><tr>
                <%
                    for (Entity fe : entity.getChildren("ufaultmap")) {
                %>
                        <td style="text-align:center"><small><b><%=fe.getName()%></b></small><br/><a href="/reparo/search/assets/Faulty?filter=<%=fe.getName()%>"><div class="btn btn"><h4><%=fe.get("count")%></h4></div></a></td>
                <%
                    }
                %>
                    </table>
                </div>
            </div>
        <% } %>

        </div>
	</div>
</div>
<script>
$("#tTable").tablesorter({sortList: [[0,1]]});
$(function() {
	$(".dialMaintenance").knob({
		readOnly: true,
		min:0,
		max:100
	});
	
	$(".dialTicketed").knob({
		readOnly: true
	});

	$( ".animated" ).each(function() {
		var num = new Number(this.value);
		num=parseFloat(num.toPrecision(2));
        $(this).val(num);
	});
});
</script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>
