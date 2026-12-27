<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="java.util.*"%>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="java.util.Calendar" %>
<%@page import="com.ebay.cloud.reparo.db.DBAccess" %>
<%@page import="com.ebay.cloud.reparo.heatmap.sensor.PSUBlackList" %>
<%@page import="java.util.Date" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="remediate" />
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
Date dateDB = null; 
String sql = "SELECT max(createTime) as create_date FROM reparo_orch.reparo_asset_alert_event;";    		
List<PSUBlackList> list = DBAccess.query(PSUBlackList.class,sql);
for (PSUBlackList tr : list){
	dateDB = tr.getCreate_date();		    		
}
Calendar calendar = Calendar.getInstance();
if(dateDB!=null){
	calendar.setTime(dateDB);
}else{
	calendar.add(Calendar.DAY_OF_MONTH, -1);	
}

String date = DateUtil.formatLocal(calendar.getTime()).substring(0,10);
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE));
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No index data found; service needs to sync indexes.
<% } else { 
    Entity entity = result.getSingle();
%>

<div class="container">
	<div class="row">
		<div class="span12">
			<div class="content-box" style="height: 2150px">
					<div class="content-box-header">
						Remediation Overview
                        <span style="float:right;font-size:.8em">
                        Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
                        </span>
					</div>
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-wrench"></i>
									Maintenance(Production Servers)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("totalAssetsPS") %></div>
												<p>Total Assets</p>
											</div>
											<div class="right"><div><%=entity.get("maintenancePS") %></div>
												<p>Maintenance Assets</p>
											</div>
                                        </div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/Faulty?filter=computetype:!Warm%20Cache"><span class="badge badge-warning"><%=entity.get("maintenancePS")%></span> Maintenance</a><br/>
                                            <a href="/reparo/search/assets/OnProbation"><span class="badge badge-info"><%=entity.get("onprobationPS")%></span> OnProbation</a><br/>
                                            <a href="/reparo/search/assets/Unbootstrapped"><span class="badge"><%=entity.get("bootstrappingPS")%></span> Bootstrapping</a><br/>
                                        </span>
										<% 
											float maintenancePercentage = Float.parseFloat(entity.get("maintenancePercentagePS"));
											String maintPerc = "";
											if(maintenancePercentage > 0) {
											    maintPerc = String.format("%.2f", maintenancePercentage) ;
											}
											String maintenanceColor = "red";
											String maintenanceColorCode = "#ff0000";
											if(maintenancePercentage <= 1) {
											    maintenanceColor = "green";
											    maintenanceColorCode = "#66CC66";
											} else if (maintenancePercentage > 1 && maintenancePercentage <= 3) {
											    maintenanceColor = "orange";
											    maintenanceColorCode = "#F89406";
											}
										
										%>
                                        <div class="circleStatsItem <%= maintenanceColor %>" >  
					                          <i>Maintenance</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=maintPerc %>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= maintenanceColorCode %>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-tags"></i> 
									Ticketing(production servers)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											<div class="left"><div><%=entity.get("maintenancePS") %></div>
												<p>Maintenance Assets</p>
											</div>
											<div class="right"><div><%=entity.get("ticketedPS") %></div>
												<p>Ticketed Assets</p>
											</div>
										</div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/Faulty?filter=ticketed:=yes"><span class="badge badge-warning"><%=entity.get("jiraTicketsPS")%></span> Jira</a><br/>
                                            <a href="/reparo/search/assets/Faulty?filter=ticketed:=yes"><span class="badge badge-inverse"><%=entity.get("traceTicketsPS")%></span> Breakfix</a><br/>
                                        </span>
										<% 
											float ticketedPercentage = Float.parseFloat(entity.get("ticketedPercentagePS"));
											String ticketedPerc1 = "";
											if(ticketedPercentage > 0) {
												ticketedPerc1 = String.format("%.2f", ticketedPercentage) ;
											}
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
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=ticketedPerc1 %>"  class="dialTicketed animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= ticketedColorCode %>" data-width="140">
					                          </div>
					                    </div>
									</div>
								</div>
							</div>

						</div>
					</div>
					</br>
					
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-wrench"></i>
									Maintenance(Warm Cache)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("totalAssetsWC") %></div>
												<p>Total Assets</p>
											</div>
											<div class="right"><div><%=entity.get("maintenanceWC") %></div>
												<p>Maintenance Assets</p>
											</div>
                                        </div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/Faulty?filter=computetype:=Warm%20Cache"><span class="badge badge-warning"><%=entity.get("maintenanceWC")%></span> Maintenance</a><br/>
                                            <a href="/reparo/search/assets/OnProbation"><span class="badge badge-info"><%=entity.get("onprobationWC")%></span> OnProbation</a><br/>
                                            <a href="/reparo/search/assets/Unbootstrapped"><span class="badge"><%=entity.get("bootstrappingWC")%></span> Bootstrapping</a><br/>
                                        </span>
										<% 
											float maintenancePercentage2 = Float.parseFloat(entity.get("maintenancePercentageWC"));
											String maintPerc2 = "";
											if(maintenancePercentage2 > 0) {
											    maintPerc2 = String.format("%.2f", maintenancePercentage2) ;
											}
											String maintenanceColor2 = "red";
											String maintenanceColorCode2 = "#ff0000";
											if(maintenancePercentage2 <= 1) {
											    maintenanceColor2 = "green";
											    maintenanceColorCode2 = "#66CC66";
											} else if (maintenancePercentage2 > 1 && maintenancePercentage2 <= 3) {
											    maintenanceColor2 = "orange";
											    maintenanceColorCode2 = "#F89406";
											}
										
										%>
                                        <div class="circleStatsItem <%= maintenanceColor2 %>" >  
					                          <i>Maintenance</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=maintPerc2 %>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= maintenanceColorCode2 %>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-tags"></i> 
									Ticketing(warm cache)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											<div class="left"><div><%=entity.get("maintenanceWC") %></div>
												<p>Maintenance Assets</p>
											</div>
											<div class="right"><div><%=entity.get("ticketedWC") %></div>
												<p>Ticketed Assets</p>
											</div>
										</div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/Faulty?filter=ticketed:=yes"><span class="badge badge-warning"><%=entity.get("jiraTicketsWC")%></span> Jira</a><br/>
                                            <a href="/reparo/search/assets/Faulty?filter=ticketed:=yes"><span class="badge badge-inverse"><%=entity.get("traceTicketsWC")%></span> Breakfix</a><br/>
                                        </span>
										<% 
											float ticketedPercentage2 = Float.parseFloat(entity.get("ticketedPercentageWC"));
											String ticketedPerc2 = "";
											if(ticketedPercentage2 > 0) {
												ticketedPerc2 = String.format("%.2f", ticketedPercentage2) ;
											}
											String ticketedColor2 = "red";
											String ticketedColorCode2 = "#ff0000";
											if(ticketedPercentage2 >= 80) {
											    ticketedColor2 = "green";
											    ticketedColorCode2 = "#66CC66";
											} else if (ticketedPercentage2 >= 70 && ticketedPercentage2 < 80) {
											    ticketedColor2 = "orange";
											    ticketedColorCode2 = "#F89406";
											}
										
										%>
										<div class="circleStatsItem <%= ticketedColor2 %>">
					                          <i>Ticketed</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=ticketedPerc2 %>"  class="dialTicketed animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= ticketedColorCode2 %>" data-width="140">
					                          </div>
					                    </div>
									</div>
								</div>
							</div>

						</div>
					</div>
					
					</br>
					
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-wrench"></i>
									Maintenance(All)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("totalAssets") %></div>
												<p>Total Assets</p>
											</div>
											<div class="right"><div><%=entity.get("maintenance") %></div>
												<p>Maintenance Assets</p>
											</div>
                                        </div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/Maintenance"><span class="badge badge-warning"><%=entity.get("maintenance")%></span> Maintenance</a><br/>
                                            <a href="/reparo/search/assets/OnProbation"><span class="badge badge-info"><%=entity.get("onprobation")%></span> OnProbation</a><br/>
                                            <a href="/reparo/search/assets/Unbootstrapped"><span class="badge"><%=entity.get("bootstrapping")%></span> Bootstrapping</a><br/>
                                        </span>
										<% 
											float maintenancePercentage3 = Float.parseFloat(entity.get("maintenancePercentage"));
											String maintPerc3 = "";
											if(maintenancePercentage3 > 0) {
											    maintPerc3 = String.format("%.2f", maintenancePercentage3) ;
											}
											String maintenanceColor3 = "red";
											String maintenanceColorCode3 = "#ff0000";
											if(maintenancePercentage3 <= 1) {
											    maintenanceColor3 = "green";
											    maintenanceColorCode3 = "#66CC66";
											} else if (maintenancePercentage3 > 1 && maintenancePercentage3 <= 3) {
											    maintenanceColor3 = "orange";
											    maintenanceColorCode3 = "#F89406";
											}
										
										%>
                                        <div class="circleStatsItem <%= maintenanceColor3 %>" >  
					                          <i>Maintenance</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=maintPerc3 %>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= maintenanceColorCode3 %>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-tags"></i> 
									Ticketing(total)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											<div class="left"><div><%=entity.get("maintenance") %></div>
												<p>Maintenance Assets</p>
											</div>
											<div class="right"><div><%=entity.get("ticketed") %></div>
												<p>Ticketed Assets</p>
											</div>
										</div>
                                        <span style="float:right">
                                            <a href="/reparo/search/assets/Faulty?filter=ticketed:=yes"><span class="badge badge-warning"><%=entity.get("jiraTickets")%></span> Jira</a><br/>
                                            <a href="/reparo/search/assets/Faulty?filter=ticketed:=yes"><span class="badge badge-inverse"><%=entity.get("traceTickets")%></span> Breakfix</a><br/>
                                        </span>
										<% 
											float ticketedPercentage3 = Float.parseFloat(entity.get("ticketedPercentage"));
											String ticketedPerc3 = "";
											if(ticketedPercentage3 > 0) {
												ticketedPerc3 = String.format("%.2f", ticketedPercentage3) ;
											}
											String ticketedColor3 = "red";
											String ticketedColorCode3 = "#ff0000";
											if(ticketedPercentage3 >= 80) {
											    ticketedColor3 = "green";
											    ticketedColorCode3 = "#66CC66";
											} else if (ticketedPercentage3 >= 70 && ticketedPercentage3 < 80) {
											    ticketedColor3 = "orange";
											    ticketedColorCode3 = "#F89406";
											}
										
										%>
										<div class="circleStatsItem <%= ticketedColor3 %>">
					                          <i>Ticketed</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=ticketedPerc3 %>"  class="dialTicketed animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= ticketedColorCode3 %>" data-width="140">
					                          </div>
					                    </div>
									</div>
								</div>
							</div>

						</div>
					</div>
					
					</br>
					
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-wrench"></i>
									LOM Availability(Production Servers)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("prodTotalLoms") %></div>
												<p>Total LOMs</p>
											</div>
											<div class="right"><div><%=entity.get("prodUnPingableLoms") %></div>
												<p><a href="/reparo/tools/unpingableloms">Unavailable LOMs</a></p>
											</div>
                                        </div>
										<% 
											float maintenancePercentage4 = Float.parseFloat(entity.get("prodUnPingableLomsPercentage"));
											String maintPerc4 = "";
											if(maintenancePercentage4 > 0) {
											    maintPerc4 = String.format("%.2f", maintenancePercentage4) ;
											}
											String maintenanceColor4 = "red";
											String maintenanceColorCode4 = "#ff0000";
											if(maintenancePercentage4 <= 10) {
											    maintenanceColor4 = "green";
											    maintenanceColorCode4 = "#66CC66";
											} else if (maintenancePercentage4 > 10 && maintenancePercentage4 <= 15) {
											    maintenanceColor4 = "orange";
											    maintenanceColorCode4 = "#F89406";
											}
										
										%>
                                        <div class="circleStatsItem <%= maintenanceColor4 %>" >  
					                          <i>Unavailable</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=maintPerc4 %>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= maintenanceColorCode4 %>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-tags"></i> 
									Lom Availability(Warm Cache)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("warmTotalLoms") %></div>
												<p>Total LOMs</p>
											</div>
											<div class="right"><div><%=entity.get("warmUnPingableLoms") %></div>
												<p><a href="/reparo/tools/unpingableloms?type=WarmCache">Unavailable LOMs</a></p>
											</div>
                                        </div>
										<% 
											maintenancePercentage4 = Float.parseFloat(entity.get("warmUnPingableLomsPercentage"));
											maintPerc4 = "";
											if(maintenancePercentage4 > 0) {
											    maintPerc4 = String.format("%.2f", maintenancePercentage4) ;
											}
											maintenanceColor4 = "red";
											maintenanceColorCode4 = "#ff0000";
											if(maintenancePercentage4 <= 10) {
											    maintenanceColor4 = "green";
											    maintenanceColorCode4 = "#66CC66";
											} else if (maintenancePercentage4 > 10 && maintenancePercentage4 <= 15) {
											    maintenanceColor4 = "orange";
											    maintenanceColorCode4 = "#F89406";
											}
										
										%>
                                        <div class="circleStatsItem <%= maintenanceColor4 %>" >  
					                          <i>Unavailable</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=maintPerc4 %>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= maintenanceColorCode4 %>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>

						</div>
					</div>
					
					</br>
					
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-wrench"></i>
									PSU Availability(Production Servers)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("prodTotalPSUs") %></div>
												<p>Total PSUs</p>
											</div>
											<div class="right"><div><%=entity.get("prodAlertedPSUs") %></div>
												<p><a href="/reparo/v2/heatmap/alertedhistory?alerttype=PSU&date=<%=date%>">Alerted PSUs</a></p>
											</div>
                                        </div>
										<% 
											float maintenancePercentage5 = Float.parseFloat(entity.get("prodAlertedPSUsPercentage"));
											String maintPerc5 = "";
											if(maintenancePercentage5 > 0) {
											    maintPerc5 = String.format("%.2f", maintenancePercentage5) ;
											}
											String maintenanceColor5 = "red";
											String maintenanceColorCode5 = "#ff0000";
											if(maintenancePercentage5 <= 10) {
											    maintenanceColor5 = "green";
											    maintenanceColorCode5 = "#66CC66";
											} else if (maintenancePercentage5 > 10 && maintenancePercentage5 <= 15) {
											    maintenanceColor5 = "orange";
											    maintenanceColorCode5 = "#F89406";
											}
										
										%>
                                        <div class="circleStatsItem <%= maintenanceColor5 %>" >  
					                          <i>Unavailable</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=maintPerc5 %>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= maintenanceColorCode5 %>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-tags"></i> 
									PSU Availability(Warm Cache)
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left"><div><%=entity.get("warmTotalPSUs") %></div>
												<p>Total PSUs</p>
											</div>
											<div class="right"><div><%=entity.get("warmAlertedPSUs") %></div>
												<p><a href="/reparo/v2/heatmap/alertedhistory?alerttype=PSU&date=<%=date%>&type=WarmCache">Alerted PSUs</a></p>
											</div>
                                        </div>
										<% 
											maintenancePercentage5 = Float.parseFloat(entity.get("warmAlertedPSUsPercentage"));
											maintPerc5 = "";
											if(maintenancePercentage5 > 0) {
											    maintPerc5 = String.format("%.2f", maintenancePercentage5) ;
											}
											maintenanceColor5 = "red";
											maintenanceColorCode5 = "#ff0000";
											if(maintenancePercentage5 <= 10) {
											    maintenanceColor5 = "green";
											    maintenanceColorCode5 = "#66CC66";
											} else if (maintenancePercentage5 > 10 && maintenancePercentage5 <= 15) {
											    maintenanceColor5 = "orange";
											    maintenanceColorCode5 = "#F89406";
											}
										
										%>
                                        <div class="circleStatsItem <%= maintenanceColor5 %>" >  
					                          <i>Unavailable</i>
					                          <span class="percent">&nbsp;&nbsp;%</span>
					                          <div style="width:120px;display:inline">
					                          	<input type="text" readonly="readonly" value="<%=maintPerc5 %>"  class="dialMaintenance animated" data-skin="tron" data-thickness=".2" data-fgColor="<%= maintenanceColorCode5 %>" data-width="140">
					                          </div>
					                    </div>
					                </div>
					            </div>
							</div>

						</div>
					</div>
			</div>

            <% if (!"0".equals(entity.get("reportHealthy"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						Remediation Jobs
                        <small>[<%=entity.get("reportHealthy")%> Servers Marked Healthy]</small>
				</div>
				<div class="row-fluid">
                    <% Chart.chartBreakfix(scookie, out, 200); %>
				</div>
			    </div>

			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						<a href="/reparo/lcmstatus/remediationmetricsall?output=csv">Remediation Metrics (All)</a>
				</div>
				<div class="row-fluid">
                    <% Chart.chartMaintenance(scookie, out, 200); %>
				</div>
			    </div>
			    
			    
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						<a href="/reparo/lcmstatus/remediationmetricsprod?output=csv">Remediation Metrics (Production Servers)</a>
				</div>
				<div class="row-fluid">
                    <% Chart.chartMaintenanceServer(scookie, out, 200); %>
				</div>
			    </div>
			    
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						<a href="/reparo/lcmstatus/remediationmetricswarmcache?output=csv">Remediation Metrics (Warm Cache)</a>
				</div>
				<div class="row-fluid">
                    <% Chart.chartMaintenanceWarmCache(scookie, out, 200); %>
				</div>
			    </div>
			    
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						<a href="/reparo/lcmstatus/offlinebmc?warmcache=false&output=csv">Offline BMC Metrics (Production Servers)</a>
				</div>
				<div class="row-fluid">
                    <% Chart.chartOfflineLom(scookie, out, 200, false); %>
				</div>
			    </div>
			    
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						<a href="/reparo/lcmstatus/offlinebmc?warmcache=true&output=csv">Offline BMC Metrics (Warm Cache)</a>
				</div>
				<div class="row-fluid">
                    <% Chart.chartOfflineLom(scookie, out, 200, true); %>
				</div>
			    </div>
			    
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						<a href="/reparo/lcmstatus/offlinepsu?warmcache=false&output=csv">Offline PSU Metrics (Production Servers)</a>
				</div>
				<div class="row-fluid">
                    <% Chart.chartOfflinePSU(scookie, out, 200, false); %>
				</div>
			    </div>
			    
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						<a href="/reparo/lcmstatus/offlinepsu?warmcache=true&output=csv">Offline PSU Metrics (Warm Cache)</a>
				</div>
				<div class="row-fluid">
                    <% Chart.chartOfflinePSU(scookie, out, 200, true); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("jiraTickets")) ||
                !"0".equals(entity.get("traceTickets"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						Opened Tickets
				</div>
				<div class="row-fluid">
                    <% Chart.chartTickets(scookie, out, 200); %>
				</div>
			    </div>
            <% } %>
            
            
            <div class="content-box" style="height:440px !important">
                    <div class="content-box-header">
                        Pending tickets Overview
                    </div>
                    <div class="row-fluid">
                        <div class="container-fluid content-box-main">
                            <div class="span6 box">
                                <div class="box-header">
                                    <i class="icon-align-justify"></i>
                                    Pending distribution
                                </div>
                                <div class="box-content">
                                    <div class="content-inner">
                                        <div class="adoption">
                                            
                                            <div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%=entity.get("ticketed")%></div>
                                                <p>Tickets</p>
                                            </div>
                                            
                                        </div>
                                        <div id="recurringChart" style="height:250px;" data-highcharts-chart="7">
                                           <script type='text/javascript'>
                                                 Highcharts.chart('recurringChart', {
                                                    chart: {
                                                        plotBackgroundColor: null,
                                                        plotBorderWidth: null,
                                                        plotShadow: false,
                                                        type: 'pie'
                                                    },
                                                    title: {
                                                        text: ''
                                                    },
                                                    tooltip: {
                                                        pointFormat: '{series.name}: <b>{point.y}</b>'
                                                    },
                                                    plotOptions: {
                                                        pie: {
                                                            allowPointSelect: true,
                                                            cursor: 'pointer',
                                                            dataLabels: {
                                                                enabled: true,
                                                                format: '<b>{point.name}</b>: {point.y}',
                                                                style: {
                                                                    color: (Highcharts.theme && Highcharts.theme.contrastTextColor) || 'black'
                                                                }
                                                            }
                                                        }
                                                    },
                                                    series: [{
                                                        name: 'number',
                                                        colorByPoint: true,
                                                        data: [
                                                            <%
                                                            List<Entity> recurringStatus = entity.getChildren("pendingDist");
                                                            for(Entity e : recurringStatus){
                                                        %>
                                                            {
                                                            name:'<%=e.get("pendingDist")%>',
                                                            y:<%=e.get("num")%>
                                                        },
                                                        <% } %>]
                                                    }]
                                                });
                                        </script>
                                        </div>
                                    </div>
                                </div>
                            </div>
                            <div class="span6 box">
                                <div class="box-header">
                                    <i class="icon-list"></i>
                                    Vendor distribution
                                </div>
                                <div class="box-content">
                                    <div class="content-inner">
                                        <div class="adoption">
                                            
                                            <div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%=entity.get("pendingVendor")%></div>
                                                <p></p>
                                            </div>
                                            
                                        </div>
                                        <div id="reasonChart" style="height:250px;" data-highcharts-chart="8">
                                            <script type='text/javascript'>
                                                 Highcharts.chart('reasonChart', {
                                                    chart: {
                                                        plotBackgroundColor: null,
                                                        plotBorderWidth: null,
                                                        plotShadow: false,
                                                        type: 'pie'
                                                    },
                                                    title: {
                                                        text: ''
                                                    },
                                                    tooltip: {
                                                        pointFormat: '{series.name}: <b>{point.y}</b>'
                                                    },
                                                    plotOptions: {
                                                        pie: {
                                                            allowPointSelect: true,
                                                            cursor: 'pointer',
                                                            dataLabels: {
                                                                enabled: true,
                                                                format: '<b>{point.name}</b>: {point.y}',
                                                                style: {
                                                                    color: (Highcharts.theme && Highcharts.theme.contrastTextColor) || 'black'
                                                                }
                                                            }
                                                        }
                                                    },
                                                    series: [{
                                                        name: 'number',
                                                        colorByPoint: true,
                                                        data: [
                                                            <% 
                                                            List<Entity> reasonStatus = entity.getChildren("pendingVendorDist");
                                                            for(Entity e : reasonStatus){
                                                        %>
                                                            {
                                                            name:'<%=e.get("pendingVendorDist")%>',
                                                            y:<%=e.get("num")%>
                                                        },
                                                        <% } %>]
                                                    }]
                                                });
                                        </script>
                                        </div>
                                    </div>
                                </div>
                            </div>
                        </div>
                    </div>
            </div>

            <% if (!"0".equals(entity.get("jiraTickets"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						ILCM Ticket Last <%=PaasContext.getProperty("jira.find.daysOld")%> Day Burndown <small>[<%=entity.get("jiraTickets")%> Faulty Ticketed]</small>
				</div>
				<div class="row-fluid">
                    <% Chart.chartBurndown(scookie, out, Entity.JIRA_SERVICE, 200); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("traceTickets"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						Breakfix Ticket Last <%=PaasContext.getProperty("trace.find.daysOld")%> Day Burndown <small>[<%=entity.get("traceTickets")%> Faulty Ticketed]</small>
				</div>
				<div class="row-fluid">
                    <% Chart.chartBurndown(scookie, out, Entity.SNOW_SERVICE, 200); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("reportHealthy"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
						Remediation Days To Breakfix
				</div>
				<div class="row-fluid">
                    <% Chart.chartDays(scookie, out, 200); %>
				</div>
			    </div>
            <% } %>

        <% if (entity.getChildren("faultmap") != null) { %>
			<!-- Fault Map Div	 -->
			<div class="content-box map-box">
				<div class="content-box-header">
						Faulty Asset Remediation Codes
				</div>
				<div class="mapDiv">
                    <table class="table table-condensed"><tbody><tr>
		        <%
		            for (Entity fe : entity.getChildren("faultmap")) { 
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
