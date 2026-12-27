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
<style>
.card{position:relative;display:-webkit-box;display:-ms-flexbox;display:flex;-webkit-box-orient:vertical;-webkit-box-direction:normal;-ms-flex-direction:column;flex-direction:column;min-width:0;word-wrap:break-word;background-color:#fff;background-clip:border-box;border:1px solid rgba(0,0,0,.125);border-radius:.25rem}.card>hr{margin-right:0;margin-left:0}.card>.list-group:first-child .list-group-item:first-child{border-top-left-radius:.25rem;border-top-right-radius:.25rem}.card>.list-group:last-child .list-group-item:last-child{border-bottom-right-radius:.25rem;border-bottom-left-radius:.25rem}.card-body{-webkit-box-flex:1;-ms-flex:1 1 auto;flex:1 1 auto;padding:1.25rem}.card-title{margin-bottom:.75rem}.card-subtitle{margin-top:-.375rem;margin-bottom:0}.card-text:last-child{margin-bottom:0}.card-link:hover{text-decoration:none}.card-link+.card-link{margin-left:1.25rem}.card-header{padding:.75rem 1.25rem;margin-bottom:0;background-color:rgba(0,0,0,.03);border-bottom:1px solid rgba(0,0,0,.125)}.card-header:first-child{border-radius:calc(.25rem - 1px) calc(.25rem - 1px) 0 0}.card-header+.list-group .list-group-item:first-child{border-top:0}.card-footer{padding:.75rem 1.25rem;background-color:rgba(0,0,0,.03);border-top:1px solid rgba(0,0,0,.125)}.card-footer:last-child{border-radius:0 0 calc(.25rem - 1px) calc(.25rem - 1px)}.card-header-tabs{margin-right:-.625rem;margin-bottom:-.75rem;margin-left:-.625rem;border-bottom:0}.card-header-pills{margin-right:-.625rem;margin-left:-.625rem}.card-img-overlay{position:absolute;top:0;right:0;bottom:0;left:0;padding:1.25rem}.card-img{width:100%;border-radius:calc(.25rem - 1px)}.card-img-top{width:100%;border-top-left-radius:calc(.25rem - 1px);border-top-right-radius:calc(.25rem - 1px)}.card-img-bottom{width:100%;border-bottom-right-radius:calc(.25rem - 1px);border-bottom-left-radius:calc(.25rem - 1px)}.card-deck{display:-webkit-box;display:-ms-flexbox;display:flex;-webkit-box-orient:vertical;-webkit-box-direction:normal;-ms-flex-direction:column;flex-direction:column}.card-deck .card{margin-bottom:15px}@media (min-width:576px){.card-deck{-webkit-box-orient:horizontal;-webkit-box-direction:normal;-ms-flex-flow:row wrap;flex-flow:row wrap;margin-right:-15px;margin-left:-15px}.card-deck .card{display:-webkit-box;display:-ms-flexbox;display:flex;-webkit-box-flex:1;-ms-flex:1 0 0%;flex:1 0 0%;-webkit-box-orient:vertical;-webkit-box-direction:normal;-ms-flex-direction:column;flex-direction:column;margin-right:15px;margin-bottom:0;margin-left:15px}}.card-group{display:-webkit-box;display:-ms-flexbox;display:flex;-webkit-box-orient:vertical;-webkit-box-direction:normal;-ms-flex-direction:column;flex-direction:column}.card-group>.card{margin-bottom:15px}@media (min-width:576px){.card-group{-webkit-box-orient:horizontal;-webkit-box-direction:normal;-ms-flex-flow:row wrap;flex-flow:row wrap}.card-group>.card{-webkit-box-flex:1;-ms-flex:1 0 0%;flex:1 0 0%;margin-bottom:0}.card-group>.card+.card{margin-left:0;border-left:0}.card-group>.card:first-child{border-top-right-radius:0;border-bottom-right-radius:0}.card-group>.card:first-child .card-header,.card-group>.card:first-child .card-img-top{border-top-right-radius:0}.card-group>.card:first-child .card-footer,.card-group>.card:first-child .card-img-bottom{border-bottom-right-radius:0}.card-group>.card:last-child{border-top-left-radius:0;border-bottom-left-radius:0}.card-group>.card:last-child .card-header,.card-group>.card:last-child .card-img-top{border-top-left-radius:0}.card-group>.card:last-child .card-footer,.card-group>.card:last-child .card-img-bottom{border-bottom-left-radius:0}.card-group>.card:only-child{border-radius:.25rem}.card-group>.card:only-child .card-header,.card-group>.card:only-child .card-img-top{border-top-left-radius:.25rem;border-top-right-radius:.25rem}.card-group>.card:only-child .card-footer,.card-group>.card:only-child .card-img-bottom{border-bottom-right-radius:.25rem;border-bottom-left-radius:.25rem}.card-group>.card:not(:first-child):not(:last-child):not(:only-child){border-radius:0}.card-group>.card:not(:first-child):not(:last-child):not(:only-child) .card-footer,.card-group>.card:not(:first-child):not(:last-child):not(:only-child) .card-header,.card-group>.card:not(:first-child):not(:last-child):not(:only-child) .card-img-bottom,.card-group>.card:not(:first-child):not(:last-child):not(:only-child) .card-img-top{border-radius:0}}.card-columns .card{margin-bottom:.75rem}@media (min-width:576px){.card-columns{-webkit-column-count:3;-moz-column-count:3;column-count:3;-webkit-column-gap:1.25rem;-moz-column-gap:1.25rem;column-gap:1.25rem}.card-columns .card{display:inline-block;width:100%}}
.card-header2{padding:.75rem 1.25rem;margin-bottom:0;background-color:rgba(208,240,191,.8);border-bottom:1px solid rgba(0,0,0,.125)}
.card-header3{padding:.75rem 1.25rem;margin-bottom:0;background-color:rgba(255,255,128,.8);border-bottom:1px solid rgba(0,0,0,.125)}
.col-sm-6{-webkit-box-flex:0;-ms-flex:0 0 25%;flex:0 0 25%;max-width:25%}
.row{display:-webkit-box;display:-ms-flexbox;display:flex;-ms-flex-wrap:wrap;flex-wrap:wrap;margin-right:-0px;margin-left:-0px}
</style>


<% 
String scookie = PaasContext.getSource(ServletUtils.getCookie(request, PaasContext.SOURCE)); 
String user = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
if ("PayPal".equalsIgnoreCase(scookie)) {
%>
    <h4 style='display:inline'><i>Reparo indexes PayPal assets for viewing and reporting. Diagnostics and remediation will be available via trusted control plane Reparo instance (coming soon).</i></h4>
<% } else { %>
    <h4 style='display:inline'><i>Reparo provides asset life cycle management: onboarding, remediation and technical refresh</i></h4>
<% } %>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="overview" />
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
<br/><br/>

<div class="row">
<div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header">
	    <font style="color:rgb(0,126,185)"><b><a href="/dashboard/reports.jsp" style="text-decoration:none">Overview Reports</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/reparo/discovery" class="card-link">Discovery</a></li>
	    <li><a href="/reparo/overview?page=/dashboard/onboarding.jsp" class="card-link">Onboarding</a></li>
	    <li><a href="/reparo/overview?page=/dashboard/remediate.jsp" class="card-link">Remediation</a></li>
	    <li><a href="/reparo/overview?page=/dashboard/metrics.jsp" class="card-link">Metrics</a></li>	    	    
	  </div>
	</div>
  </div>
  
   <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header">
	    <font style="color:rgb(0,126,185)"><b><a href="#" style="text-decoration:none">Capacity Management</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/dashboard/tools/assetsselection.jsp" class="card-link">WarmCache Health Check</a></li>	    
	    <li><a href="/reparo/racks/onboardingracks">Onboarding Racks</a></li>
	    <li><a href="/reparo/racks">All Racks</a></li>
	    <br/>	    	    	    	    	  
	  </div>
	</div>
  </div>  
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header">
	    <font style="color:rgb(0,126,185)"><b><a href="#" style="text-decoration:none">Power Management</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/reparo/powermanagement/assetspoweredoff" class="card-link">Assets Powered Off</a></li>
	    <li><a href="/reparo/powermanagement/unreachablelom" class="card-link">Unreachable LOMs</a></li>
	    <li><a href="/reparo/v2/heatmap/alertedhistory" class="card-link">PSU Alerts History</a></li>
	    <br/>	 	       	   
	  </div>
	</div>
  </div>
  
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header">
	    <font style="color:rgb(0,126,185)"><b><a href="/reparo/jobs?excludejobname=RegisterAssetJob" style="text-decoration:none">Jobs</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/dashboard/jobdesc.jsp" class="card-link">Job Design</a></li>
	    <li><a href="/reparo/workflow/tasks" class="card-link">Workflow Tasks</a></li>
	    <br/>	    
	  </div>
	</div>
  </div>
</div>
<br/><br/><br/>


<div class="row">   
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header2">
	    <font style="color:rgb(0,126,185)"><b><a href="/reparo/v2/heatmap/alerted" style="text-decoration:none">Alerted Assets</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/reparo/v2/heatmap/alerted?type=lom" class="card-link">LOM Alerts</a></li>
	    <li><a href="/reparo/v2/heatmap/alerted?type=disk" class="card-link">Disk Alerts</a></li>
	    <li><a href="/reparo/v2/heatmap/alerted?type=sensor" class="card-link">Sensor Alerts</a></li>
	    <br/>	    	    	  
	  </div>
	</div>
  </div>
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header2">
	    <font style="color:rgb(0,126,185)"><b><a href="/dashboard/tools/assetshwstatus.jsp" style="text-decoration:none">Assets Status</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/dashboard/tools/lomalerts.jsp" class="card-link">Lom Ping Overview</a></li>
	    <li><a href="/dashboard/tools/lomstatus.jsp" class="card-link">Lom Password Rotation</a></li>
	    <li><a href="/dashboard/tools/assetshwstatus.jsp" class="card-link">Overall Search</a></li>
	    <br/>	    
	  </div>
	</div>
  </div>
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header2" style="color:rgb(208,240,191)">
	    <font style="color:rgb(0,126,185)"><b><a href="/reparo/search/assets/Faulty" style="text-decoration:none">Faulty Assets</a></b></font>
	  </div>  
	  <div class="card-body">	  	
	  	<li><a href="/reparo/search/assets/Error" class="card-link">Errored Assets</a></li>    
	    <li><a href="/reparo/search/recurring" class="card-link">Recurring Faulty Assets</a></li>
	    <li><a href="/dashboard/breakfixmetrics.jsp" class="card-link">Breakfix Metrics</a></li>
	    <br/>	    	    
	  </div>
	</div>
  </div>
    <div class="col-sm-6">
	<div class="card" style="width: 18rem;color:rgb(208,240,191)">
	  <div class="card-header2">
	    <font style="color:rgb(0,126,185)"><b><a href="#" style="text-decoration:none">Assets Metrics</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/dashboard/sel.jsp" class="card-link">SEL Query</a></li>
	    <li><a href="/dashboard/sdr.jsp" class="card-link">SDR Query</a></li>
	    <li><a href="/dashboard/disksmart.jsp" class="card-link">SMART Query</a></li>
	    <br/>	    
	  </div>
	</div>
  </div>
</div> 


<br/><br/><br/>
<div class="row">
<div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header3">
	    <font style="color:rgb(0,126,185)"><b><a href="#" style="text-decoration:none">DCTS Tools</a></b></font>
	  </div>  
	  <div class="card-body">
	  	<li><a href="/reparo/lcmstatus/dctscalendar" class="card-link">DCTS Calendar</a></li>
	  	<li><a href="/reparo/lcmstatus/l1autoticketrules" class="card-link">L1 Auto Ticketing</a></li>    
	    <li><a href="/reparo/lcmstatus/sitesupportcandidates" class="card-link">L1 Support Candidates</a></li>
	    <br/>	    	   	    
	  </div>
	</div>
  </div>
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header3">
	    <font style="color:rgb(0,126,185)"><b><a href="#" style="text-decoration:none">Techrefresh Tools</a></b></font>
	  </div>  
	  <div class="card-body">
	  	<li><a href="/dashboard/cleanup/index.jsp" class="card-link">Cleanup Tool</a></li>    
	  	<li><a href="/dashboard/techrefreshinsight.jsp">Techrefresh Insight</a></li>
	  	<li><a href="/reparo/techrefresh/vm">Techrefresh VMs</a></li>
	  	<br/>	  		    	   	   
	  </div>
	</div>
  </div>
  <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ||
                     		PaasContext.getSetProperty("maf.tools.accesslist").contains((String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header3">
	    <font style="color:rgb(0,126,185)"><b><a href="/dashboard/maf/index.jsp" style="text-decoration:none">MAF Tools</a></b></font>
	  </div>  
	  <div class="card-body">    
	    <li><a href="/dashboard/maf/validateperipheraltarget.jsp" class="card-link">Schedule Maintenance Peripheral</a></li>	    
	    <li><a href="/reparo/maf/jobs?days=14&filter=all&user=<%=user%>" class="card-link">My MAF Jobs</a></li>
	    <li><a href="/reparo/maf/dashboard?days=30&user=<%=user%>" class="card-link">My Dashboard</a></li>
	    <br/>	    
	  </div>
	</div>
  </div>
  <% } %>
  <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>    
  <div class="col-sm-6">
	<div class="card" style="width: 18rem;">
	  <div class="card-header3">
	    <font style="color:rgb(0,126,185)"><b><a href="/dashboard/tools/index.jsp" style="text-decoration:none">Other Tools</a></b></font>
	  </div>  
	  <div class="card-body">
	  	<li><a href="/dashboard/tools/massquery.jsp" class="card-link">Mass Query</a></li>    
	    <li><a href="/dashboard/tools/tessapi.jsp" class="card-link">Tess API Utilitiy</a></li>
	    <li><a href="/dashboard/tools/createbreakfix.jsp" class="card-link">Bulk Create Breakfix Tickets</a></li>
	    <br/>	    	    
	  </div>
	</div>
  </div>
  <% } %>
 
</div>


<br/><br/><br/>
<%@include file="../health/services.jsp"%>




</div>
<%@include file="../apifooter.jsp"%>
