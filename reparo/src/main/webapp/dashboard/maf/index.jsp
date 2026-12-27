<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="java.net.URLEncoder" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="maf" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> MAF Tools
        </div>
        <div class="box-table">
        
			<div class="content-inner">
			<ul>
				<li style="margin-bottom:8px;"><a href="addassetwithparts.jsp">Record Asset With Parts Ready</a></li>
				<li style="margin-bottom:8px;"><a href="requestparts.jsp">Request Parts</a></li>
				<li style="margin-bottom:8px;"><b>Schedule Maintenance:</b>
					<ul>
						<li style="margin-top:8px;margin-bottom:8px;"><a href="validateperipheraltarget.jsp">Peripheral</a></li>
						<li style="margin-top:8px;margin-bottom:8px;"><a href="viewfirmwaredata.jsp">Firmware via Pxeboot</a></li>
						<li style="margin-top:8px;margin-bottom:8px;"><a href="validatehardwaretarget.jsp">Hardware</a></li>
						<li style="margin-top:8px;margin-bottom:8px;"><a href="firmwarenrinput.jsp">Firmware via OS (No Reboot)</a></li>
						<li style="margin-bottom:8px;"><a href="schedule.jsp">Other</a></li>
					</ul>
				</li>
				<li style="margin-bottom:8px;"><b>View Maintenance Jobs:</b>
					<ul>
						<li style="margin-top:8px;margin-bottom:8px;"><a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>&filter=all&user=<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>">My MAF Jobs</a></li>
						<li style="margin-bottom:8px;"><a href="/reparo/maf/jobs?days=<%=PaasContext.getProperty("maf.jobs.history.days")%>&filter=all">All MAF Jobs</a></li>
					</ul>
				</li>
				<li style="margin-bottom:8px;"><b>Dashboard:</b>
					<ul>
						<li style="margin-top:8px;margin-bottom:8px;"><a href="/reparo/maf/dashboard?days=30&user=<%=(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME)%>">My Dashboard</a></li>
						<li style="margin-bottom:8px;"><a href="/reparo/maf/dashboard?days=30">Admin Dashboard</a></li>
						<li style="margin-bottom: 8px;"><a href="/reparo/maf/proactivescan">Proactive Health Scan</a></li>
						<li style="margin-bottom: 8px;"><a href="/reparo/maf/unhealthypools">Unhealthy Pools</a></li>
						<li style="margin-bottom: 8px;"><a href="/reparo/maf/delosaudit">Delos Audit</a></li>
						<li style="margin-bottom: 8px;"><a href="/reparo/maf/nudataaudit">Nudata Audit</a></li>
						<li style="margin-bottom:8px;"><a href="processtarget.jsp">View Targeted Pods</a></li>
					</ul>
				</li>
			</ul>
			</div>
	        	        
	    </div>
    </div>       
</div>
<%@include file="../../apifooter.jsp"%>
