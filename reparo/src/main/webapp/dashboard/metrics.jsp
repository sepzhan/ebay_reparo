<%@page import="java.util.*"%>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.config.Health" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.util.Chart" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../header.jsp"%>
<% 
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE)); 
if ("PayPal".equalsIgnoreCase(scookie)) {
%>
    <h4 style='display:inline'><i>Reparo indexes PayPal assets for viewing and reporting. Diagnostics and remediation will be available via trusted control plane Reparo instance (coming soon).</i></h4>
<% } else { %>
    <h4 style='display:inline'><i>Reparo provides asset life cycle management: onboarding, remediation and technical refresh</i></h4>
<% } %>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="metrics" />
</jsp:include>
<script type="text/javascript">//<![CDATA[
    $(window).on("load",
        function() {
            REPAROUTIL.trackApp(2062663,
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
%>

<div class="container">
	<div class="row">
		<div class="span12">

            <% if (!"0".equals(entity.get("reportRemediated"))) { %>
			    <div class="content-box map-box" style="height:380px !important">
				<div class="content-box-header">
                    Reparo Activity Report
                    <span style="float:right;font-size:.8em">
                    Last Indexed: <%=DateUtil.format(result.getIndexTime())%>
                    </span>
				</div>
				<div class="row-fluid">
                    <% Chart.chartRemediation(scookie, out, 300); %>
				</div>
			    </div>
            <% } %>

			<div class="content-box" style="height:440px !important">
					<div class="content-box-header">
						Hardware Overview
					</div>
					<div class="row-fluid">
						<div class="container-fluid content-box-main">
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-align-justify"></i>
									Racks
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%= entity.get("totalRacks") %></div>
												<p>Racks</p>
											</div>
											
										</div>
										<div id="rackchart" style="height:250px;"></div>
					                </div>
					            </div>
							</div>
							<div class="span6 box">
								<div class="box-header">
									<i class="icon-list"></i>
									Class Of Service
								</div>
								<div class="box-content">
									<div class="content-inner">
										<div class="adoption">
											
											<div class="left" style="width:100%;border-right:none;box-shadow:none;"><div><%= entity.get("totalAssets") %></div>
												<p>Assets</p>
											</div>
											
										</div>
										<div id="coschart" style="height:250px;"></div>
					                </div>
					            </div>
							</div>
						</div>
					</div>
			</div>

            <% if (!"0".equals(entity.get("reportBootstrapped"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
                    <%=entity.get("reportBootstrapped")%> Assets Bootstrapped
				</div>
				<div class="row-fluid">
                    <% Chart.chartSpline(scookie, out, "Assets Bootstrapped", "assets_bootstrapped", 200); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("reportHealthy"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
                    <%=entity.get("reportHealthy")%> Servers Remediated 
				</div>
				<div class="row-fluid">
                    <% Chart.chartSpline(scookie, out, "Marked Healthy", "marked_healthy", 200); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("reportRebooted"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
                    <%=entity.get("reportRebooted")%> Servers Rebooted
				</div>
				<div class="row-fluid">
                    <% Chart.chartSpline(scookie, out, "Rebooted Servers", "servers_reboot", 200); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("reportVMReset"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
                    <%=entity.get("reportVMReset")%> VMs Rebooted
				</div>
				<div class="row-fluid">
                    <% Chart.chartSpline(scookie, out, "Rebooted VMs", "vms_reset", 200); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("reportRecoveredComputes"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
                    <%=entity.get("reportRecoveredComputes")%> Servers Recovered for Reuse
				</div>
				<div class="row-fluid">
                    <% Chart.chartSpline(scookie, out, "Recovered Servers", "computes_deleted", 200); %>
				</div>
			    </div>
            <% } %>

            <% if (!"0".equals(entity.get("reportRecoveredInstances"))) { %>
			    <div class="content-box map-box" style="height:240px !important">
				<div class="content-box-header">
                    <%=entity.get("reportRecoveredInstances")%> VMs Recovered for Reuse
				</div>
				<div class="row-fluid">
                    <% Chart.chartSpline(scookie, out, "Recovered VMs", "instances_deleted", 200); %>
				</div>
			    </div>
            <% } %>

			<!-- Health Overview Div	 -->
            <%@include file="../health/services.jsp"%>

		</div>
	</div>
</div>
<script>
$(function() {
    REPAROCHART.generateRackInfo('rackchart', <%=entity.get("slcrack")%>,
        <%=entity.get("lvsrack")%>, <%=entity.get("phxrack")%>, <%=entity.get("amsrack")%>, <%=entity.get("sydrack")%>,
        <%=entity.get("luxrack")%>);
    REPAROCHART.generateCOSInfo('coschart', <%=entity.get("cosProduction")%>,
        <%=entity.get("cosQA")%>, 
        <%=entity.get("cosSandbox")%>, 
        <%=entity.get("cosSecure")%>);
	$(".dialMaintenance").knob({
		readOnly: true,
		min:0,
		max:10
	});
	
	$(".dialTicketed").knob({
		readOnly: true
	});
	$( ".animated" ).each(function() {
		var dis = this;
		$({value: 0}).animate({value: $(dis).attr("value")}, {
		    duration: 1000,
		    easing:'swing',
		    step: function() 
		    {
		    	var num = new Number(this.value);
		    	var n=num.toPrecision(2);
		        $(dis).val(n).trigger('change');
		    }
		});
	});
});
</script>
<% } %>
</div>
<%@include file="../apifooter.jsp"%>