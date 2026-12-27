<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<%@page import="java.net.URLEncoder" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<div class="resultdata">
    <div class="span11 box" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Reparo Tools
        </div>
        <div class="box-table">  
       	    <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>    
		        <div class="content-inner">
		        <a href="flask.jsp">Salt Execution Utilitiy</a><br/>
		        </div>
		       	<div class="content-inner">
		        <a href="tessapi.jsp">Tess API Utilitiy</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/tools/payloadvalidator">Payload Validator</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/tools/skueditor">Sku Editor</a><br/>
		        </div>
				<div class="content-inner">
		        <a href="/reparo/tools/skusensoreditor">Sku Sensor Editor</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/tools/configeditor">Properties Editor</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/v2/heatmap/psublacklist">PSU Alert Blacklist</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/v2/heatmap/gpublacklist">GPU Validation Whitelist</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/v2/heatmap/defineselerror">Define SEL Errors</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/v2/heatmap/bmcremediation">BMC Remediation Dependency</a><br/>
		        </div>
		        <div class="content-inner">
		        <a href="/reparo/v2/heatmap/cmosremediation">CMOS Remediation Dependency</a><br/>
		        </div>
	   	    	<div class="content-inner">
	      		<a href="createbreakfix.jsp">Bulk Create Breakfix Tickets</a><br/>
	        	</div>
				<div class="content-inner">
					<a href="/dashboard/tools/createSiteServiceTickets.jsp">Bulk Create Site Tickets</a><br/>
				</div>
	        <% } %>
	        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %> 
	   	    	<div class="content-inner">
	      		<a href="closejiratickets.jsp">Close Jira Tickets</a><br/>
	        	</div>
	        <% } %> 
	        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %> 
	   	    	<div class="content-inner">
	      		<a href="configureswitch.jsp">Configure Switch</a><br/>
	        	</div>
	        <% } %>
	        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %> 
	   	    	<div class="content-inner">
	      		<a href="modifyrr.jsp">Change Reserved Resource for multiple assets</a><br/>
	        	</div>
	        <% } %>
	        <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) || 
	        		AuthManager.getInstance().isSKUEditor((String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
				<div class="content-inner">
					<a href="createyamlsku.jsp">Create SKU from Yaml</a><br />
				</div>
			<% } %> 
			<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %> 
	   	    	<div class="content-inner">
	      		<a href="marktechrefresh.jsp">Mark Racks as Tech Refresh</a><br/>
	        	</div>
	        <% } %>
	        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %> 
	   	    	<div class="content-inner">
	      		<a href="markhealthy.jsp">Mark Tech Refresh Racks as Healthy</a><br/>
	        	</div>
	        <% } %>
			<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %> 
	   	    	<div class="content-inner">
	      		<a href="executejobinbulk.jsp">Run Selected Job on Multiple Assets</a><br/>
	        	</div>
	        	<div class="content-inner">
	      		<a href="massquery.jsp">Mass Query</a><br/>
	        	</div>
	        <% } %>
	        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %> 
	   	    	<div class="content-inner">
	      		<a href="executevmjobinbulk.jsp">Run Selected Job on Multiple VMs</a><br/>
	        	</div>
	        <% } %>
	        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %> 
	            <div class="content-inner">
	      			<a href="/reparo/zoneeditor/overview">Zone Editor</a><br/>
				</div>
			<% } %>
			<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
				<div class="content-inner">
					<a href="/reparo/remediate/getrebootserviceinfo">Reboot Self Service Editor</a><br/>
				</div>
			<% } %>
			<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
				<div class="content-inner">
					<a href="/reparo/tools/getspcs">SPC Editor</a><br/>
				</div>
			<% } %>
			<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
				<!-- <div class="content-inner">
					<a href="/dashboard/tools/easydashboard.jsp">Easy Dashboard</a><br/>
				</div> -->
			<% } %>
			<% if (StringUtils.containsIgnoreCase("jingzhang1,svenumbaka,knikolov,_REPARO_ADMIN",(String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
				<div class="content-inner">
					<a href="/dashboard/tools/cmscleanup.jsp">CMS Cleanup Utility</a><br/>
				</div>
			<% } %>
			<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %> 
            <div class="content-inner">
                <a href="/dashboard/tools/domain_config_editor.jsp">Domain Config Editor</a><br/>
            </div>
            <% } %>
			<% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) || 
						PaasContext.getSetProperty("rack.sku.update.users").contains((String) request.getAttribute(LoginUtil.AUTH_COOKIE_NAME))) { %>
				<div class="content-inner">
					<a href="updateracksku.jsp">Update Rack/Asset SKU</a><br />
				</div>
			<% } %>
		</div>
    </div>       
</div>
<%@include file="../../apifooter.jsp"%>
