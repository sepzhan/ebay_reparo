<%@page import="com.ebay.cloud.reparo.api.Assets"%>
<%@page import="com.ebay.cloud.reparo.util.LOG"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.domainconfig.*" %>
<%@page import="com.ebay.cloud.reparo.domainconfig.DomainConfigConstants.DOMAIN" %>
<%@page import="com.ebay.cloud.reparo.iaas.IaasManager" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.lcm.*" %>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Collections" %>
<%
if (pageContext.getAttribute("asset") != null) {
    String uname = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
    Entity hasset = (Entity)pageContext.getAttribute("asset");
    Entity hphyServer = hasset.getSingleChild("phy_server");
    Entity hrack = hasset.hasSingleChild("rack") ? hasset.getSingleChild("rack") : null;
    boolean stratusrack = true, ironicrack = false;
    boolean supportedaz = true;
    if (hrack != null) {
        stratusrack = Validator.isStratusRack(hrack.get(StateConstants.OWNER)) &&
            !StateServerUtil.isRackBlacklisted(hrack.getName());
        ironicrack = Validator.isIronicRack(hrack.get(StateConstants.OWNER)) &&
                !StateServerUtil.isRackBlacklisted(hrack.getName());
        supportedaz = Validator.supportedAvailabilityZone(hrack.getName(),
        		StateServer.getInstance().getAllAvailabilityZones());
    }
    String az = hasset.contains(StateConstants.ZONE)?hasset.get(StateConstants.ZONE):null;
    boolean managedByIronic = "ironic".equalsIgnoreCase(hasset.get(StateConstants.OWNER));
    boolean ironicaz = false;
    if(!StringUtils.isBlank(az)){
    	if(PaasContext.getListProperty("ironic.supported.azs").contains(az)){
    		ironicaz = true;
    	}
    }
    String remediations = hasset.get("remediationactions");
    if (remediations == null) {
        remediations = "";
    }
    boolean serverOk = (hphyServer == null || !"NORMAL".equalsIgnoreCase(hphyServer.get(StateConstants.ADMINSTATUS)));
    boolean hypervisor = (hphyServer != null && StateConstants.COMPUTETYPE_ESX.equals(hphyServer.get(StateConstants.COMPUTETYPE)));
    EntityResult osprofiles = IaasManager.getInstance().osProfiles(false, false);
    String divId = hasset.getName().replaceAll(":", "_");
    
    Boolean hCloudNativeAsset = "true".equalsIgnoreCase(hasset.get(StateConstants.CLOUD_NATIVE));
    Boolean hCloudAsset = StringUtils.equalsIgnoreCase(StateConstants.OPENSTRATUS_RESERVED_RESOURCE,
			hasset.get(StateConstants.RESERVED_RESOURCE));
%>
    <div class="span11 thumbnail" style="margin:4px">
        <h4 style="display:inline"><%=hasset.getName()%></h4> 
            <% if (hasset.contains(StateConstants.TICKET)) { %>
                <% pageContext.setAttribute("ticket", hasset.get(StateConstants.TICKET)); %>
                <%@include file="ticket.jsp"%>
            <% } %>
            <% if (hasset.contains(StateConstants.FAULT)) { %>
                <a href="#" id="<%=hasset.getName()%>" rel="popover" data-placement="bottom" data-content="<%=hasset.get(StateConstants.FAULT)%>" data-original-title="Fault Details"><i class="icon-thumbs-down"></i></a>
            <% } %>
            <% if (supportedaz) { %>
                <span style="background:#faa732"><a title="Run Diagnostics" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>"><i class="icon-eye-open"></i></a></span>
            <% } %>
            <span style="float:right">
            <script type="text/javascript">
            document.write(writeFeedBox("<%=hasset.getName()%>", false));
            document.write(writeSaveBox("asset:<%=hasset.getName()%>"));
            </script>
            </span>
            <div class="navcog" style="margin-left:40px"><ul class="nav nav-list">
                <li class="dropdown" id="iasset">
                <a class="btn dropdown-toggle" data-toggle="dropdown" href="#i-asset">
                <i class="icon-cog"></i> <b class="caret"></b></a>
                <ul class="dropdown-menu">
                <% if (PaasContext.getListProperty("auth.bmmaintain.users").contains(uname)) { %>
                	<li><a id="ttbmmaintenance" rel="popover" data-trigger="hover" onclick="return confirm('You have verified that all services are down or have been disabled?');" href="/reparo/remediate/bmmaintenance/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>/">BM Maintenance</a></li>
                <% } %>
                <% if (((stratusrack && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) || ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) && supportedaz))) { %>
                    <li><a href="#bootstrapasset" id="ttbootstrapasset" rel="popover" data-trigger="hover" data-toggle="modal">Bootstrap Asset <%=(stratusrack && remediations.indexOf("BOOTSTRAPASSET") >= 0) ? "(recommended)" : " " %></a></li>
                <% } else { %>
                    <li class="disabled">Bootstrap Asset</li>
                <% } %>
                
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <% if (remediations.indexOf("BIOSBOOT") >= 0) { %>
		                <li><a id="ttbootbios" rel="popover" data-trigger="hover" onclick="return confirm('Boot this asset to the bios?');" href="/reparo/remediate/biosboot/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Boot to BIOS</a></li>
                    <% } else { %>
                        <li class="disabled">Boot to BIOS</li>
                    <% } %>
                <% } %>
                <% if (AuthManager.getInstance().isBurninUser(uname) && supportedaz && "Maintenance".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS))) { %>
                        <li><a id="ttburnin" rel="popover" data-trigger="hover" onclick="return confirm('Do burn-in test on the asset?');" href="/reparo/flask/burnintest/<%=ServletUtils.urlEncode(hasset.getName())%>">Burn-in Test</a></li>
                <% } else { %>
                        <li class="disabled">Burn-in Test (Wipes All Disks!)</li>
                <% } %>
                <li><a target=_blank id="ttcmsbrowser" rel="popover" data-trigger="hover" href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=hasset.getName()%>">CMS Browser</a></li>
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) || AuthManager.getInstance().isSKUEditor(uname) ) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		            <% if (remediations.indexOf("DELETECOMPUTE") >= 0 && !"RR-OpenStratus".equals(hasset.get(StateConstants.RESERVED_RESOURCE))) { %>
		                <li><a id="ttdeletecompute" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset? <%=(!serverOk ? "(Server is not SACHECK)" : "")%>');" data-toggle="modal" href="#deletecompute">Delete Compute</a></li>
                    <% } else { %>
                        <li class="disabled">Delete Compute</li>
                    <% } %>
                <% } %>
                
                <% if (("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) || "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		            <% if (hphyServer==null) { %>
		                <li><a id="tttestcreatecompute" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset and ready for a provision test?');" data-toggle="modal" href="#testcreatecompute">Test Create Compute</a></li>
                    <% } else { %>
                        <li class="disabled">Test Create Compute</li>
                    <% } %>
                <% } %>
                <% if (("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) || "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		            <% if (hasset.contains(StateConstants.TICKET) && StringUtils.isNotBlank(hasset.get(StateConstants.SKU)) && hasset.get(StateConstants.SKU).toLowerCase().indexOf("dell")>-1) { %>
		                <li><a id="tttestcreatevendorrma" rel="popover" data-trigger="hover" onclick="return confirm('Are you sure to open a vendor RMA ticket on this asset?');" data-toggle="modal" href="#createvendorrma">Create Vendor RMA</a></li>
                    <% } else { %>
                        <li class="disabled">Create Vendor RMA</li>
                    <% } %>
                <% } %>
                <% if (supportedaz) { %>
                    <li><a id="ttdiagnostics" rel="popover" data-trigger="hover" onClick="$('body').addClass('loading');" href="/reparo/diagnostics/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Diagnostics</a></li>
                <% } %>
                 <% if (((stratusrack && "RR-OpenStratus".equals(hasset.get(StateConstants.RESERVED_RESOURCE))) && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) && supportedaz && ironicaz && !"ironic".equals(hasset.get(StateConstants.OWNER))) { %>
                    <li><a href="#registerironicasset" id="ttregisterironicasset" rel="popover" data-trigger="hover" data-toggle="modal">Register to Ironic</a></li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) && hphyServer!=null && StateConstants.COMPUTETYPE_OPENSTRATUS.equalsIgnoreCase(hphyServer.get(StateConstants.COMPUTETYPE))){ %>
                	<li><a id="ttdisablehypervisor" href="#disablec3hypervisor-<%=hasset.getName()%>" data-toggle="modal">Disable C3 Hypervisor</a></li>
                <% } else { %>
                	<li class="disabled">Disable C3 Hypervisor</li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) && hphyServer!=null && StateConstants.COMPUTETYPE_OPENSTRATUS.equalsIgnoreCase(hphyServer.get(StateConstants.COMPUTETYPE))){ %>
                	<li><a id="ttenablehypervisor" href="#enablec3hypervisor-<%=hasset.getName()%>" data-toggle="modal">Enable C3 Hypervisor</a></li>
                <% } else { %>
                	<li class="disabled">Enable C3 Hypervisor</li>
                <% } %>
                
                <!-- <% if (((stratusrack && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)))|| ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)))) { %>
                  <li><a id="ttfaultyesx" rel="popover" data-trigger="hover" href="#faultyesxmigrate" data-toggle="modal" href="/reparo/remediate/faultyesxmigrate/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Faulty ESX Migrate</a></li>
                <% } else { %>
                	<li class="disabled">Faulty ESX Migrate</li>
                <% } %>
                 -->
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
		            <% if (true)  { %>                  
                        <li><a id="ttfixasset" rel="popover" data-trigger="hover" href="/reparo/bootstrap/ilom/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Fix Asset Model (fixes lom)</a></li>
                    <% } else { %>
                        <li class="disabled">Fix Asset Model(fixes lom)</li>
                    <% }%>
                <% } %>
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
		            <% if (true)  { %>                  
                        <li><a id="ttfixassetr" rel="popover" data-trigger="hover" href="/reparo/bootstrap/ilomrecursive/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Fix Asset Model advanced (fixes lom recursively)</a></li>
                    <% } else { %>
                        <li class="disabled">Fix Asset Model advanced (fixes lom recursively)</li>
                    <% }%>
                <% } %>
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		            <% if ("Maintenance".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS)))  { %>                  
                        <li><a id="ttfixassetjob" rel="popover" data-trigger="hover" href="/reparo/remediate/fixasset/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Fix Asset</a></li>
                    <% } else { %>
                        <li class="disabled">Fix Asset</li>
                    <% }%>
                <% } %>
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		            <% if ("Maintenance".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS)))  { %>                  
                        <li><a id="ttfixassetjob" rel="popover" data-trigger="hover" href="/reparo/remediate/fixasset/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>?updatestatus=false">Fix Asset(No Status Change)</a></li>
                    <% } else { %>
                        <li class="disabled">Fix Asset(No Status Change)</li>
                    <% }%>
                <% } %>
                
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		            <% if ("Maintenance".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS)))  { %>                  
                        <li><a id="ttcloseactivefaults" rel="popover" data-trigger="hover" onclick="if(confirm('Close all existing active hw faults in AHFDB of this asset?')){closeActiveFaults();}" >Close AHFDB Faults</a></li>
                    <% } else { %>
                        <li class="disabled">Close AHFDB Faults</li>
                    <% }%>
                <% } %>
                
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                        <li><a id="tthwdiagnostics" rel="popover" data-trigger="hover" onclick="return confirm('Perform hardware diagnostics on the asset?');" href="/reparo/flask/hwdiagnostics/<%=ServletUtils.urlEncode(hasset.getName())%>">Hardware Diagnostics</a></li>
                <% } else { %>
                        <li class="disabled">Hardware Diagnostics</li>
                <% } %>
                 <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && supportedaz) { %>
                        <li><a id="tthwvalidation" rel="popover" data-trigger="hover" onclick="return confirm('Do hardware validation test on the asset?');" href="/reparo/flask/hwvalidationforenduser/<%=ServletUtils.urlEncode(hasset.getName())%>">Hardware Validation Test</a></li>
                <% } else { %>
                        <li class="disabled">Hardware Validation Test</li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && supportedaz) { %>
                        <li><a id="tthwvalidationext" rel="popover" data-trigger="hover" onclick="return confirm('Do extended hardware validation test on the asset?');" href="/reparo/flask/hwvalidationextended/<%=ServletUtils.urlEncode(hasset.getName())%>">Hardware Validation Test(Extended)</a></li>
                <% } else { %>
                        <li class="disabled">Hardware Validation Test(Extended)</li>
                <% } %>
                <% if (stratusrack && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                    <li><a id="ttfixassetfd" rel="popover" data-trigger="hover" href="/reparo/remediate/fixfaultdomain/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Fix Fault Domain</a></li>
                <% } %>
                <li><a id="ttjobs" rel="popover" data-trigger="hover" href="/reparo/jobs/<%=ServletUtils.urlEncode(hasset.getName())%>">Jobs</a></li>
                
                <!-- 
                <% if ((stratusrack && ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) || PaasContext.getListProperty("ctx.liveesxmigrate.users").contains(uname))) { %>
		            <% if (remediations.indexOf("LIVEMIGRATION") >= 0)  { %>
                        <li><a id="ttesxmigrate" rel="popover" data-trigger="hover" href="#liveesxmigrate" data-toggle="modal" onclick="return confirm('This is a server serving live traffic. Are you sure you want to Migrate?');">Live ESX Migrate</a></li>
                    <% } else { %>
                        <li class="disabled">Live ESX Migrate</li>
                    <% }%>
                <% } %>
                 -->
                 
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <% if (remediations.indexOf("MARKHEALTHY") >= 0) { %>
                    	<% if (!StateConstants.COMPUTETYPE_CASSINI.equalsIgnoreCase(hasset.get(StateConstants.COMPUTETYPE))) { %>
                    	    <% if (LifeCycleManager.getInstance().isManaged(hasset.getName())) { %>
                            <li class="disabled">Mark Healthy</li>
                        	<% } else { %>
                        	<li><a id="ttmarkhealthy" rel="popover" data-trigger="hover" onclick="return confirm('Mark the asset as Healthy? Diagnostic checks will be performed before allowing the asset health change (but no PXE boot or register asset).');" href="/reparo/remediate/healthy/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Mark Healthy</a></li>
                        	<% } %>
                        <% } %>

                    <% } else { %>
                        <li class="disabled">Mark Healthy</li>
                    <% } %>
                    
                    <% if (true) { %>
                        <li><a id="ttmarkrepairedhealthypxe" rel="popover" data-trigger="hover" onclick="return confirm('Mark the asset as repaired and validate the health of the asset? Perform full diagnostic checks including PXE booting to reregister the asset.');" href="/reparo/remediate/repaired_healthyasset/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Mark Repaired/Validate Health</a></li>                                                                                  
                    <% } else { %>
                        <li class="disabled">Mark Repaired/Validate Health</li>
                    <% } %>
                    
                    <li><a id="ttmodifystatus" rel="popover" data-trigger="hover" href="/reparo/assets/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>?page=/dashboard/changestatus.jsp">Modify Status (Health, Admin, Asset)</a></li>
                    <% if (remediations.indexOf("MARKUNHEALTHY") >= 0) { %>
                        <li><a id="ttmaintenance" rel="popover" data-trigger="hover" href="#maintenance" data-toggle="modal">Mark Hardware Maintenance</a></li>
                    <% } else { %>
                        <li class="disabled">Mark Hardware Maintenance</li>
                    <% } %>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <li><a id="ttreservedresource" rel="popover" data-trigger="hover" href="#reservedresource" data-toggle="modal">Modify Reserved Resource</a></li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <li><a id="ttmanagedby" rel="popover" data-trigger="hover" href="#managedby" data-toggle="modal">Modify Managed By</a></li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <li><a id="ttsyncticket" rel="popover" data-trigger="hover" href="#syncticket" data-toggle="modal">Sync Ticket</a></li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <li><a id="ttsetlomip" rel="popover" data-trigger="hover" href="#setlomip" data-toggle="modal">Set LOM IP</a></li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                    <li><a id="ttsetsubstate" rel="popover" data-trigger="hover" href="#setsubstate" data-toggle="modal">Set Capacity Substate</a></li>
                <% } %>
                 <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))
                		 ) {
                	 Boolean isHadoopDomain = null;
                	 if(hasset.contains("assetDomain") && hasset.get("assetDomain") != null) {
                		 isHadoopDomain = StringUtils.equalsIgnoreCase(DOMAIN.HADOOP.getName(), hasset.get("assetDomain"));
                	 } else {
                		 isHadoopDomain = DomainConfigManager.getInstance().isDomain(DOMAIN.HADOOP,hasset.getName());
                	 }
                		 if(isHadoopDomain) {
                		 
                		 %>
		              <li><a id="ttnotifyasset" rel="popover" data-trigger="hover" href="/reparo/tickets/hadoopHealthy/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Notify Asset Healthy</a></li>
		         <% }} %>
                <% if (stratusrack && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
                	<% if (remediations.indexOf("OFFBOARDC3HYPERVISOR") >= 0) { %>
		                <li><a id="ttoffboardhypervisor" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset?');" href="/reparo/remediate/offboardc3/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Offboard C3 Hypervisor</a></li>
		            <% } %>
                <% } %> 
                <% if (supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <% if (serverOk || remediations.indexOf("POWERCYCLE") >= 0) { %>
                        <li><a id="ttpoweroff" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset? <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/poweroff/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Poweroff Asset</a></li>
                        <li><a id="ttpoweroff" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset? <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/powersoftoff/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Poweroff Asset(gracefully)</a></li>
                        <li><a id="ttpoweron" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset? <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/poweron/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Poweron Asset</a></li>
		                <li><a id="ttpowercycle" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset? <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/powercycle/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Powercycle Asset</a></li>
                    <% } else { %>
                        <li class="disabled">Poweroff Asset</li>
                        <li class="disabled">Poweron Asset</li>
                        <li class="disabled">Powercycle Asset</li>
		            <% } %>
		         <% } %> 
		         <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) || AuthManager.getInstance().isSKUEditor(uname)) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
		            <% if (hphyServer == null) { %>
                    	<li><a id="ttprovision" rel="popover" data-trigger="hover" href="#provisioncompute" data-toggle="modal">Provision Compute</a></li>
                	<% } else { %>
                		<li class="disabled">Provision Compute</li>
                	<% } %> 
               	<% } %> 
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		            <% if ("Maintenance".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS))) { %>
		                <li><a id="ttpxeboot" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset? <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/pxeboot/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">PXE Boot/Re-register Asset</a></li>
                    <% } else { %>
                        <li class="disabled">PXE Boot/Re-register Asset</li>
		            <% } %>
		            <% if (hphyServer != null && "Maintenance".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS))) { %>
		                <li><a id="ttpxereboot" rel="popover" data-trigger="hover" onclick="return confirm('You have verified the node server is NOT IN USE on this asset? <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/pxereboot/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">PXE Boot/Re-register Asset, then Reboot Compute</a></li>
                    <% } else { %>
                        <li class="disabled">PXE Boot/Re-register Asset, then Reboot Compute</li>
		            <% } %>		            
                    <% if (stratusrack && supportedaz && hphyServer != null &&
                        ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) ||
                         (remediations.indexOf("REBOOT") >= 0))) { %>
                        <li><a id="ttreboot" rel="popover" data-trigger="hover" onclick="return confirm('You have verified that all services are down or have been disabled? <%=(hypervisor ? "All VMs will be POWERED UP after reboot!" : "")%> <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/reboot/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Reboot Server</a></li>
                    <% } else { %>
                        <li class="disabled">Reboot Server</li>
                    <% } %>
               <% } %> 

		       <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <% if (hphyServer != null && !"Tess".equalsIgnoreCase(hasset.get(StateConstants.OWNER))) { %>
                    	<li><a id="ttreimage" rel="popover" data-trigger="hover" onclick="return confirm('Reimage the node server on this asset?');" href="/reparo/servers/reimageview/<%=hphyServer.getName()%>?rackid=<%=hasset.get(StateConstants.RACKID)%>&assetid=<%=hasset.getName()%>">Reimage Baremetal</a></li>
                    <% } else { %>
                        <li class="disabled">Reimage Baremetal</li>
                    <% } %>
                    <% if (remediations.indexOf("RESETASSET") >= 0) { %>
                        <li><a id="ttresetasset" rel="popover" data-trigger="hover" onclick="return confirm('You wish to PXE boot, rollback compute and then reregister this asset? <%=(!serverOk ? "(Server is not in SACHECK)" : "")%>');" href="/reparo/remediate/reset/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Reset Asset</a></li>
                    <% } else { %>
                        <li class="disabled">Reset Asset</li>
                    <% } %>
                <% } %>
                <% if (stratusrack && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) && hphyServer != null) { %>
                	<% if (remediations.indexOf("RESETESX") >= 0) { %>
                		<li><a id="ttresetesx" rel="popover" data-trigger="hover" onclick="return confirm('You have verified that the ESX Node Server is dead on this asset?');" href="/reparo/remediate/resetesx/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>/">Reset ESX</a></li>
                	<% } else { %>
                        <li class="disabled">Reset ESX</li>
                    <% } %>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		               <li><a id="ttrestricteddata" rel="popover" data-trigger="hover" href="/reparo/assets/restricteddata/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Restricted Data Verification</a></li>
                <% } %>
                <% if ((stratusrack || "true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))) && supportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
                    <% if (remediations.indexOf("TESTVM") >= 0) { %>
                        <li><a id="tttestvm" rel="popover" data-trigger="hover" onclick="return confirm('You have verified that the ESX Node Server exists on this asset?');" href="/reparo/remediate/testvm/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>/<%=hphyServer.get(StateConstants.IPADDRESS)%>">Test VM</a></li>
                    <% } else { %>
                        <li class="disabled">Test VM</li>
                    <% } %>	
                <% } %>	
                <% if (((stratusrack && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) || ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) && (hphyServer == null) && supportedaz))) { %>
                    	<li><a id="ttunbootstrap" rel="popover" data-trigger="hover" href="#decom-<%=hasset.getName()%>" data-toggle="modal">Unbootstrap Asset</a></li>
                	<% } else { %>
                   	<li class="disabled">Unbootstrap Asset</li>
                	<% } %>
                <% if (supportedaz) { %>
		            <li><a id="ttvalidatesku" rel="popover" data-trigger="hover" href="/reparo/sku/validate/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Validate SKU</a></li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && !managedByIronic) { %>
                    <li><a href="/reparo/assets/ironicform/<%=ServletUtils.urlEncode(hrack.getName())%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Register to Ironic</a></li>
                <% } %>
                <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE)) && managedByIronic) { %>
            		<li><a href="#deironic-<%=divId%>" data-toggle="modal">Deregister from Ironic</a></li>
        		<% } %>
        		
        		<% if (stratusrack && hCloudAsset && !hCloudNativeAsset && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		        	<li role="presentation" class="divider"></li>
		            <li><a href="#cloudnativeregister" data-toggle="modal">Register to Cloud Native</a></li>
		        <% } %>
        		<% if (stratusrack && hCloudAsset && hCloudNativeAsset && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
		        	<li role="presentation" class="divider"></li>
		            <li><a href="#cloudnativederegister" data-toggle="modal">Deregister from Cloud Native</a></li>
		            <li><a href="#cloudnativeupdate" data-toggle="modal">Update Cloud Native Registration</a></li>
		        <% } %>
                
                </ul></li>
            </ul></div>
        &nbsp;
        <% if ("Healthy".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS))) { %>
            <span class="alert-success asset_health_status">Healthy</span>
        <% } else if (StringUtils.isBlank(hasset.get(StateConstants.HEALTHSTATUS))) { %>
            <span class="alert-info asset_health_status">Unknown</span>
        <% } else if ("OnProbation".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS))) { %>
            <span class="alert-info asset_health_status">OnProbation</span>
        <% } else if ("Maintenance".equalsIgnoreCase(hasset.get(StateConstants.HEALTHSTATUS))) { %>
            <span class="alert-error asset_health_status">Maintenance</span>
        <% } else { %>
            <span class="alert-error asset_health_status"><%=hasset.get(StateConstants.HEALTHSTATUS)%></span>
        <% } %>
        <% if (hasset.contains(StateConstants.RACKTICKET)) { %>
            &nbsp; &nbsp;
            <% pageContext.setAttribute("ticket", hasset.get(StateConstants.RACKTICKET)); %>
            <%@include file="ticket.jsp"%> <small>(Rack Ticket)</small>
        <% } %>
        
        <% if (hphyServer == null && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
        	&nbsp;&nbsp;<a class="btn btn-mini" rel="popover"  onclick="return confirm('Will trigger a job to run full hardware tests on this asset and file breakfix ticket if issue detected. Are you sure to continue?');" data-content="This will attempt to trigger a job to run full hardware tests on this asset and file breakfix ticket if issue detected" href="/reparo/remediate/fixasset/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">Health Check</a>
        <% }%>
        <br/>
        <% if (hphyServer == null) { %>
            <i>Unprovisioned</i>
        <% } else { %>
            <b><%=hphyServer.get(StateConstants.FQDN)%> / <%=hphyServer.get(StateConstants.IPADDRESS)%></b>
            &nbsp; &nbsp;
            <% if ("NORMAL".equalsIgnoreCase(hphyServer.get(StateConstants.ADMINSTATUS))) { %>
                <span class="alert-success">NORMAL</span>
            <% } else if ("SACHECK".equalsIgnoreCase(hphyServer.get(StateConstants.ADMINSTATUS))) { %>
                <span class="alert-error">SACHECK</span>
            <% } else { %>
                <span class="alert-info"><%=hphyServer.get(StateConstants.ADMINSTATUS)%></span>
            <% } %>
        <% } %>
        <% if (!stratusrack) { %>
            <!--<br/><font color="#990033"><b>Asset is not in a stratus rack, functionality is limited.</b></font>-->
        <% } %>
        <% if (!supportedaz) { %>
            <br/><font color="#990033"><b>The availability zone is not supported by this Reparo instance, functionality is limited.</b></font>
        <% } %>
    </div>

    <div class="modal fade hide" id="maintenance">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Move Asset to Maintenance</h3>
        This dialog is for populating a hardware failure not diagnosed by Reparo that
        needs to be fixed by the breakfix team.  Use the 
        <a href="/reparo/assets/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>?page=/dashboard/changestatus.jsp">Modify Status (Health, Admin, Asset)</a> option for all other maintenance changes.
        </div>
        <form id="maintenance-form" method="post"
            action="/reparo/remediate/maintenance/<%=hasset.get(StateConstants.RACKID)%>/<%=hasset.getName()%>" onsubmit="if($('#faultdesc').val() == '') {alert('Please enter description');return false}" >
        <div class="modal-body">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr valign=top><td><b>Faultcode</b></td>
            <td><select name="faultcode">
            <option value="DISKFULL">DISKFULL</option>
            <option value="HARDWARE" SELECTED>HARDWARE</option>
            <option value="POWEROFF">POWEROFF</option>
            <option value="LOM">LOM</option>
            <option value="RAID">RAID</option>
            <option value="STRATUSMODEL">STRATUSMODEL</option>
            <option value="VCENTER">VCENTER</option>
        </select></td></tr>
        <% if (hphyServer != null) { %>
            <tr valign=top><td><b>Admin Status</b></td>
                <td><select name="adminstatus">
                <option value="">-- No Change --</option>
                <option value="SACHECK">SACHECK</option>
                <option value="BRCHECK">BRCHECK</option>
            </select></td></tr>
        <% } %>
        </table>
        <b>Health Description</b><br/>
        <input id="faultdesc" type="text" class="input-xxlarge" name="faultdesc" value="">
        </div>
        <div class="modal-footer">
        <button class="btn" data-dismiss="modal" aria-hidden="true">Cancel</button>
        <input class="btn btn-primary" type="submit" value="Move Maintenance">
        </div>
        </form>
    </div>
	
	
	<div class="modal fade hide" id="poweron">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Power On Asset</h3>
        </div>
        <form id="maintenance-form" method="get"
            action="/reparo/remediate/poweron/<%=hasset.get(StateConstants.RACKID)%>/<%=hasset.getName()%>" onsubmit="if($('#poweronreason').val() == '') {alert('Please enter reason');return false}" >
        <div class="modal-body">        
        <b>Reason</b><br/>
        <input id="poweronreason" type="text" class="input-xxlarge" name="poweronreason" value="">
        </div>
        <div class="modal-footer">
        <button class="btn" data-dismiss="modal" aria-hidden="true">Cancel</button>
        <input class="btn btn-primary" type="submit" value="Submit">
        </div>
        </form>
    </div>
    
    
	<div class="modal fade hide" id="decom-<%=hasset.getName()%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Unbootstrap Rack: <%=hasset.getName()%></h3>
        </div>
        <div class="modal-body">
        <form id="d-form" method="POST" action="/reparo/bootstrap/unbootstrap/<%=hasset.getName()%>"
            onsubmit="if($('#reason').val() == '') {alert('Please enter unbootstrap reason');return false}">
        <b>Decom Reason</b><br/>
        <input id="reason" type="text" class="input-xxlarge" name="reason" value="">
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Decom">
        </div>
        </form>
    </div>
    
    <div class="modal fade hide" id="switchvpcnetwork-<%=hasset.getName()%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Asset Id: <%=hasset.getName()%></h3>
        </div>
        <div class="modal-body">
        <form id="d-form" method="POST" action="/reparo/remediate/ironic/vrf/<%=ServletUtils.urlEncode(hasset.getName())%>/switchvpcnetwork"
            onsubmit="if($('#vpc').val() == '') {alert('Please enter vpc');return false}">
        <b>Enter the vpc here</b><br/>
        <input id="vpc" type="text" class="input" name="vpc" value="">
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Switch VPC Network">
        </div>
        </form>
    </div>
    
    <div class="modal fade hide" id="disablec3hypervisor-<%=hasset.getName()%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Disable C3 Hypervisor - <%=hasset.getName()%></h3>
        </div>
        <div class="modal-body">
        <form id="dis-form" method="POST" action="/reparo/remediate/disablec3Hypervisor/<%=hrack.getName()%>/<%=hasset.getName()%>"
            onsubmit="return validateForm()">
        <div>
        <b>Disable Hypervisor Reason: </b>&nbsp;
        <span><select id="disablereason" name="reason">
		    <option>--select one--</option>
		    <% List<String> reasonList = PaasContext.getListByComma("phantom.disable.reasons");
		   	for (String reason : reasonList) {
		   	%>
		    	<option><%=reason %></option>
		    <% } %>
	    </select>
	    </span>
	    </div>
	    
	    <div style="display:none;" id="selectconditional">
	    <label for="otherreason">Other reason:</label>
        <input id="otherreason" type="text" class="input-xxlarge" name="otherreason" value="">
        </div>
        
        <input type="radio" id="offboard1" name="offboard" value="offboard allowed"> Disable HV - offboard will be allowed
  		</br>
  		<input type="radio" id="offboard2" name="offboard" value="dont offboard"> Disable HV - don't offboard
  		
  		<div id="conditional">
  		</br><b>Change Request</b>
  		<a rel="popover"  data-content="A valid Change Request ID that is approved by your Manager!"><i class="icon-question-sign"></i></a>
  		<input id="ticketid" type="text" name="ticketid" value="" placeholder="CHNGE28842015">
  		</div>
  		
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Disable Hypervisor">
        </div>
        </form>
    </div>
    
    <div class="modal fade hide" id="enablec3hypervisor-<%=hasset.getName()%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Enable C3 Hypervisor - <%=hasset.getName()%></h3>
        </div>
        <div class="modal-body">
        <form id="en-form" method="POST" action="/reparo/remediate/enablec3Hypervisor/<%=hrack.getName()%>/<%=hasset.getName()%>"
            onsubmit="if($('#enablereason').val() == null || $('#enablereason').val().length === 0) {alert('Please enter reason for enabling hypervisor');return false}">
        <b>Enable Hypervisor Reason</b><br/>
        <input id="enablereason" type="text" class="input-xxlarge" name="reason" value="">
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Enable Hypervisor">
        </div>
        </form>
    </div>
    
    <div class="modal fade hide" id="reservedresource">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Changed Reserved Resource</h3>
        </div>
        <div class="modal-body">
        <form id="rr-form" method="post" enctype="multipart/form-data">
        <input id="rr-rackid" type="hidden" name="rackid" value="<%=hasset.get(StateConstants.RACKID)%>">
        <input id="rr-assetid" type="hidden" name="assetid" value="<%=hasset.getName()%>">
        <select id="rr-name" name="reservedresource">
        <% 
        List<Entity> reservedResourceList = null;
        if(hasset.getSingleChild("reservedResources") != null) {
        	reservedResourceList = hasset.getSingleChild("reservedResources").getChildren("reservedResourceList");
        } else {
        	EntityResult reservedResources = StateServer.getInstance().getAllReservedResources(StateServer.SOURCE.DEFAULT);
            Collections.sort(reservedResources.getResult());
            reservedResourceList = reservedResources.getResult();
        }
        for (Entity rr: reservedResourceList) { %>
            <option value="<%=rr.getName()%>" <% if (rr.getName().equals(hasset.get(StateConstants.RESERVED_RESOURCE))) { out.write("selected"); } %>><%=rr.getName()%></option>
        <% } %>
        </select>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="reservedResource()">Update</a>
        </div>
    </div>
    
    <div class="modal fade hide" id="managedby">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Change Managed By</h3>
        </div>
        <div class="modal-body">
        <form id="mb-form" method="post" enctype="multipart/form-data">        
        <input id="mb-assetid" type="hidden" name="assetid" value="<%=hasset.getName()%>">
        Value:&nbsp; <select id="mb-owner" name="managedby">        
            <option value="tess" <% if ("Tess".equalsIgnoreCase(hasset.get(StateConstants.OWNER))) { out.write("selected"); } %>>Tess</option>
            <option value="ironic" <% if ("Ironic".equalsIgnoreCase(hasset.get(StateConstants.OWNER))) { out.write("selected"); } %>>Ironic</option>
            <option value="stratus" <% if ("Stratus".equalsIgnoreCase(hasset.get(StateConstants.OWNER))) { out.write("selected"); } %>>Stratus</option>
        </select><br/>
        Reason: <input id="mb-message" type="text" name="message" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="managedBy()">Update</a>
        </div>
    </div>
    
    <div class="modal fade hide" id="syncticket">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Sync Ticket</h3>
        </div>
        <div class="modal-body">
        <form id="st-form" method="post" enctype="multipart/form-data">        
        <input id="st-assetid" type="hidden" name="assetid" value="<%=hasset.getName()%>">
        Days: <input id="st-days" type="text" name="days" value="60">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="syncTicket()">Sync</a>
        </div>
    </div>
    
    <div class="modal fade hide" id="setlomip">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Set LOM IP</h3>
        </div>
        <div class="modal-body">
        <form id="setlomip-form" method="post" enctype="multipart/form-data">        
        <input id="setlomip-assetid" type="hidden" name="assetid" value="<%=hasset.getName()%>">
        Lom IP: <input id="setlomip-lomip" type="text" name="lomip" value=""><br/>
        Lom FQDN: <input id="setlomip-lomfqdn" type="text" name="lomfqdn" value=""><br/>
        Lom MAC(optional): <input id="setlomip-lommac" type="text" name="lommac" value=""> &nbsp;&nbsp;&nbsp; <input type="checkbox" name="checkserial" id="setlomip-checkserial" checked>&nbsp;Check Serial#<br/>
        Reason: <input id="setlomip-message" type="text" name="message" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="setLomIP()">Update</a>
        </div>
    </div>
    
    
    <div class="modal fade hide" id="setsubstate">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Set Capacity Substate</h3>
        </div>
        <div class="modal-body">
        <form id="setsubstate-form" method="post" enctype="multipart/form-data">        
        <input id="setsubstate-assetid" type="hidden" name="assetid" value="<%=hasset.getName()%>">
        Substate: 
	        <select id="setsubstate-substate" name="subState">	        
	            <option value="FailinPlace" selected>FailinPlace</option>
	            <option value="Maintenance" >Maintenance</option>
	            <option value="TechRefresh" >TechRefresh</option>
	            <option value="Healthy" >Healthy</option>	            	               
        	</select><br/>        
        Reason: <input id="setsubstate-message" type="text" name="message" value="">
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="setSubstate()">Update</a>
        </div>
    </div>
    
    <!-- 
    <div class="modal fade hide" id="faultyesxmigrate">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Faulty ESX Migrate</h3>
        </div>       
        <form id="fm-form" method="GET" action="/reparo/remediate/faultyesxmigrate/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">
        <div class="modal-body">
        <label>
       		<input type="checkbox" name="isopenstratus" value="true"> <b>Flexup with Openstratus</b>
        </label>
        <label>
       		<input type="checkbox" name="dontnotifytenants" value="true"> <b>Do not Send Email Notification to Tenants</b>
        </label>   
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Migrate">
        </div>
        </form>
    </div>
     -->
    
    <% if (hphyServer != null) { %>
        <div class="modal fade hide" id="deletecompute">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Delete Compute</h3>
        </div>       
        <form id="fm-form" method="GET" action="/reparo/remediate/deletecompute/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>/<%=hphyServer.get(StateConstants.IPADDRESS)%>">
        <div class="modal-body">       
        <label>
       		<b>Reason</b><br/>
        	<input id="reason" type="text" class="input-xxlarge" name="reason" value="" required>
        </label> 
        <label>
       		<input type="checkbox" name="notifytenants" value="true"> &nbsp;<b>Send email notification to Owners of Compute if exist.</b>
        </label>  
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Delete">
        </div>
        </form>
        </div>
    <% }else{ %>
    	<div class="modal fade hide" id="testcreatecompute">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Test Create Compute</h3>
        </div>       
        <form id="fm-form" method="GET" action="/reparo/remediate/provisiontest/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">
        <div class="modal-body">   
        <label>
       		<input type="checkbox" name="notifytenants" value="true"> &nbsp;<b>Send email notification to Owners of Asset if exist.</b>
        </label> 
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Start">
        </div>
        </form>
        </div>
    <%} %>
    
    <div class="modal fade hide" id="createvendorrma">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Create Vendor RMA</h3>
        </div>       
        <form id="fm-form" method="POST" action="/reparo/remediate/createvendorrma/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">
        <div class="modal-body">   
        <label>
       		<b>reported issue</b><br/>
       		<textarea id="issue"  rows="5" cols="500" style="width:500px" name="issue" value="" required></textarea><br/>
       		<b>short description</b><br/>
       		<input id="description" type="text" style="width:500px" name="description" value="" required>
        </label>  
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Start">
        </div>
        </form>
    </div>
    
    <!--
    <div class="modal fade hide" id="liveesxmigrate">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Live ESX Migrate</h3>
        </div>       
        <form id="fm-form" method="GET" action="/reparo/remediate/faultyesxmigrate/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>">
        <div class="modal-body">
        <input id="livemigration" type="hidden" name="livemigration" value="true">
        <h5>Change Reserved Resource to :
        <% if (hphyServer != null) { %>
	        <select id="reservedResource" name="reservedResource">
	        <% for (String rr : PaasContext.getListProperty("ReservedResources.available")) { %>
	            <option value="<%=rr%>" <% if (rr.equals(hasset.get(StateConstants.RESERVED_RESOURCE))) { out.write("selected"); } %>><%=rr%></option>
	        <% } %>
        <% } %>
        </select>
        <label>
       		<input type="checkbox" name="dontnotifytenants" value="true"> <b>Do not Send Email Notification to Tenants</b>
        </label>   
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Migrate">
        </div>
        </form>
    </div>
    -->
    
    <div class="modal fade hide" id="provisioncompute">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Provision Compute</h3>
        </div>
        <form id="bmp-form" method="POST" action="/reparo/assets/provision/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>"
            onsubmit="if($('#environment').val() == '') {alert('Please enter the environment name where the compute needs to be created');return false}">
        <div class="modal-body">       
        <input id="bmp-rackid" type="hidden" name="rackid" value="<%=hasset.get(StateConstants.RACKID)%>">
        <input id="bmp-assetid" type="hidden" name="assetid" value="<%=hasset.getName()%>">
        <table border=0 cellpadding=2 cellspacing=2>
        <tr><td>Choose Image: </td>
        <td>
        <select id="bmp-imagename" name="imagename">
        <% if (osprofiles != null && osprofiles.getResult().size() > 0) { %>
	        <% for (Entity osprofile : osprofiles.getResult()) { %>
	        	<% if (osprofile.getName().indexOf("vm") < 0) { %>
	            	<option value="<%=osprofile.getName()%> <%=osprofile.get("version")%>"><%=osprofile.getName()%> - <%=osprofile.get("version")%></option>
	            <% } %>
	        <% } %>
	    <% } %>
        </select>
        </td>
        </tr>
        <tr>
        	<td>Enter the Environment: </td>
        	<td> <input id="environment" type="text" class="input-large" name="environment" placeholder="Eg: Voyager-Prod, Stratus-Cassini"></td>
        </tr>
        </table>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Provision">
        </div>
        </form>
    </div>

    <div class="modal fade hide" id="bootstrapasset">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Bootstrap Asset</h3>
        </div>
        <div class="modal-body">
        We will re-run the MiniOS payload through the register asset flow.  
        This action should have no impact on an existing node server.<br/>
        <form id="ba-form" method="POST" >
        
        <h5>Reserved Resource:
        <% if (hphyServer != null) { %>
      	 	<%= hasset.get(StateConstants.RESERVED_RESOURCE) == null ? "RR label not found" : hasset.get(StateConstants.RESERVED_RESOURCE) %>
        <%} else { %>
	        <select id="reservedResource" name="reservedResource">
	            <option value="-1">--select one--</option>
	            
	        <% 
	        List<Entity> reservedResourceList2 = null;
	        if(hasset.getSingleChild("reservedResources") != null) {
	        	reservedResourceList2 = hasset.getSingleChild("reservedResources").getChildren("reservedResourceList");
	        } else {
	        	EntityResult reservedResources = StateServer.getInstance().getAllReservedResources(StateServer.SOURCE.DEFAULT);
	            Collections.sort(reservedResources.getResult());
	            reservedResourceList2 = reservedResources.getResult();
	        }
	        
	        for (Entity r: reservedResourceList2) { 
	        	String rr = r.getName();
	        %>
	            <option value="<%=rr%>" <% if (rr.equals(hasset.get(StateConstants.RESERVED_RESOURCE))) { out.write("selected"); } %>><%=rr%></option>
	        <% } %>
        <% } %>
        </select>
        <h5>Resource Capability:
        <% if (hphyServer != null) { %>
      	 	<%= hasset.get(StateConstants.CLASS_OF_SERVICE) == null ? "COS not found" : hasset.get(StateConstants.CLASS_OF_SERVICE) %> 
        <%} else { %>
	        <select id="resourceCapability" name="resourceCapability">
	            <option value="-1">--select one--</option>
	        <% for (String rc : PaasContext.getListProperty("ResourceCapability.available")) { %>
	            <option value="<%=rc%>" <% if (rc.equals(hasset.get(StateConstants.CLASS_OF_SERVICE))) { out.write("selected"); } %>><%=rc%></option>
	        <% } %>
        <% } %>
        </select>
        <label style="visibility:hidden">
       		<input type="checkbox" name="movetoironic" value="true">&nbsp; <b> Register To Ironic</b>
        </label>
        </h5>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="bootstrapAsset()">Bootstrap</a>
        </div>
    </div>
    
    
    <div class="modal fade hide" id="registerironicasset">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Register to Ironic Asset</h3>
        </div>
        <div class="modal-body">
       Modify asset to be managed by Ironic for provisioning. RegisterAssetJob is performed to fix model if any or skips to ironic registration if model is good.
        <form id="ri-form" method="POST" >
        <input type="hidden" name=reservedResource value="RR-OpenStratus"/>
        <input type="hidden" name=movetoironic value="true"/>
        <input type="hidden" name=resourceCapability value="Production"/>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="registerIronicAsset()">Register to Ironic</a>
        </div>
    </div>

	<div class="modal fade hide" id="deironic-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h3>Deregister <%=hasset.getName()%></h3>
	        </div>
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span><%= hasset.getName() %> will be removed from Ironic service, are you sure?</span>
		        <form id="i-form" method="POST" action="/reparo/assets/deironic/<%=hrack.getName()%>/<%=hasset.getName()%>">
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Deregister">
		        </form>
			</div>
	 </div>
	 
	 
	 <div class="modal fade hide" id="cloudnativeregister">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h3>Register to Cloud Native <%=hasset.getName()%></h3>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/asset/<%=hrack.getName()%>/<%=hasset.getName()%>/CLOUDNATIVE">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This asset will be registered to Cloud Native, are you sure?</span>
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Register">
			</div>
			</form>
	 </div>
	 
	 <div class="modal fade hide" id="cloudnativeupdate">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h3>Update Cloud Native <%=hasset.getName()%></h3>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/asset/<%=hrack.getName()%>/<%=hasset.getName()%>/CLOUDNATIVE">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This asset cloud native information will be updated, are you sure?</span>
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Update">
			</div>
			</form>
	 </div>
	 
	 <div class="modal fade hide" id="cloudnativederegister">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h3>Deregister from Cloud Native <%=hasset.getName()%></h3>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/asset/<%=hrack.getName()%>/<%=hasset.getName()%>/UNCLOUDNATIVE">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This asset will be deregistered from Cloud Native, are you sure?</span>
		        
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Deregister">
			</div>
			 </form>
	 </div>

    <script type="text/javascript">
    
   		$('#disablereason').on('change', function () {
   			if (this.value == 'Other') {
   			    $("#selectconditional").show();
   			} else {
   			    $("#selectconditional").hide();
   			}
    	});
    
	    var conditionalContent = $('#conditional'),
	    group = $('input[type=radio][name=offboard]');
		group.change(function() {
			conditionalContent.toggle(group.filter(':checked').val() === 'dont offboard');
		}).change();
	    
		function validateForm() {
			var reason = $("#disablereason").val();
			var otherreason = $("#otherreason").val();
			if (reason == "--select one--" && !document.getElementById('offboard1').checked && !document.getElementById('offboard2').checked) {
				alert("Please enter a valid reason and select the offboard option.");
				return false;
			} else if (reason == "--select one--" || (reason == "Other" && (otherreason = null || otherreason.length == 0))) {
				alert("Please enter a valid reason for disabling hypervisor.");
				return false;
			} else if (!document.getElementById('offboard1').checked && !document.getElementById('offboard2').checked) {
				alert("Please select the offboard HV option.");
				return false;
			}		
			return true;
		}
		
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        function reservedResource() {
            $('#reservedresource').modal('hide');
            handleSuccess("Modifying Reserved Resource, please wait one moment...");
            SS.call("assets/reservedresource",
                {   'rackid': $('#rr-rackid').val(),
                    'assetid': $('#rr-assetid').val(),
                    'reservedresource': $('#rr-name option:selected').val() },
                updateCB);
        }
        function managedBy() {
            $('#managedby').modal('hide');
            handleSuccess("Modifying managedBy, please wait one moment...");
            SS.call("assets/managedby",
                {   'message': $('#mb-message').val(),
                    'assetid': $('#mb-assetid').val(),
                    'owner': $('#mb-owner option:selected').val() },
                updateCB);
        }
        function syncTicket() {
            $('#syncticket').modal('hide');
            handleSuccess("Syncing tickets, please wait one moment...");
            SS.call("assets/syncticket",
                {   'days': $('#st-days').val(),
            		'callpeers':'yes',
                    'assetid': $('#st-assetid').val() },
                updateCB);
        }
        function closeActiveFaults() {
            //$('#closeactivefaults').modal('hide');
            handleSuccess("Closing active AHFDB faults, please wait one moment...");
            SS.call("assets/closeactivefaults",
                {   
            		'clearsel':'yes',
                    'assetid': $('#st-assetid').val() },
                updateCB);
        }
        function setLomIP() {
            $('#setlomip').modal('hide');
            handleSuccess("Setting LOM IP, please wait one moment...");
            SS.call("assets/setlomip",
                {   'message': $('#setlomip-message').val(),
                    'assetid': $('#setlomip-assetid').val(),
                    'lomfqdn': $('#setlomip-lomfqdn').val(),
                    'checkserial': $('#setlomip-checkserial').attr('checked'),
                    'lommac': $('#setlomip-lommac').val(),
                    'lomip': $('#setlomip-lomip').val() },
                updateCB);
        }
        function setSubstate() {            
        	$('#setsubstate').modal('hide');
            handleSuccess("Setting capacity substate, please wait one moment...");
            SS.call("assets/capacity/state/"+$('#setsubstate-assetid').val(),
                {   'message': $('#setsubstate-message').val(),                    
                    'substate': $('#setsubstate-substate').val() },
                updateCB);
        }
        function bootstrapAsset() {
            $('#bootstrapasset').modal('hide');
            handleSuccess("Initiating asset bootstrap, please wait one moment...");
            $('body').addClass('loading');
            var url = "/reparo/bootstrap/registerasset/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>";
            $("#ba-form").attr("action", url);
            $("#ba-form").attr("type", "POST");
            $("#ba-form").submit();
        }
        
        function registerIronicAsset() {
            $('#registerironicasset').modal('hide');
            handleSuccess("Initiating action to manage asset by ironic, please wait one moment...");
            $('body').addClass('loading');
            var url = "/reparo/bootstrap/registerasset/<%=ServletUtils.urlEncode(hasset.get(StateConstants.RACKID))%>/<%=ServletUtils.urlEncode(hasset.getName())%>";
            $("#ri-form").attr("action", url);
            $("#ri-form").attr("type", "POST");
            $("#ri-form").submit();
        }

        $(function () {
            $("#ttbootstrapasset").popover({
                title: 'Bootstrap Asset',
                content: 'Re-run the MiniOS payload through the register asset flow. This action should have no impact on an existing node server. <br/><a href="/dashboard/jobdesc.jsp?job=BootstrapJob">Job Design BootstrapJob</a><br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttbmmaintenance").popover({
                title: 'BM Maintenance',
                content: 'Check the BM health and perform maintenance actions. <br/><a href="/dashboard/jobdesc.jsp?job=BMMaintenanceJob">Job Design BMMaintenanceJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttregisterironicasset").popover({
                title: 'Ironic Asset Registration',
                content: 'Modify asset to be managed by Ironic for provisioning. RegisterAssetJob is performed to fix model if any, skips to ironic registration if model is good.<br/><a href="/dashboard/jobdesc.jsp?job=RegisterAssetJob">Job Design RegisterAssetJob</a><br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttbootbios").popover({
                title: 'Boot to BIOS',
                content: 'Run /dhcp/ilom_control -h <hostname> -a bios through the dhcp server. <br/><a href="/dashboard/jobdesc.jsp?job=BiosBootJob">Job Design BiosBootJob</a><br/><b>Server downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttburnin").popover({
                title: 'Burn-in Test',
                content: 'Run burn-in test from miniOS',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttcmsbrowser").popover({
                title: 'CMS Browser',
                content: 'Go to the CMS browser for this ASSET.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttdeletecompute").popover({
                title: 'Delete Compute',
                content: 'Run delete compute payload through the Stratus API. <br/><a href="/dashboard/jobdesc.jsp?job=DeletecomputeJob">Job Design DeletecomputeJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#tttestcreatecompute").popover({
                title: 'Test Create Compute',
                content: 'Based on the managedBy value of this asset, run create compute payload through the Stratus, Ironic or Tess API for a provision test and delete the creation at the end.<br/><a href="/dashboard/jobdesc.jsp?job=CreateComputeJob">Job Design CreateComputeJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#tttestcreatevendorrma").popover({
                title: 'Create Vendor RMA',
                content: 'Create vendor RMA ticket with input reason<br/><a href="/dashboard/jobdesc.jsp?job=CreateComputeJob">Job Design CreateVendorRMAJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttdiagnostics").popover({
                title: 'Diagnostics',
                content: 'Run diagnostic check against the asset to check system health via miniOS log, network detail, and CMS modeling. <br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttfaultyesx").popover({
                title: 'Faulty ESX Migrate',
                content: 'Migrate all the VMs off a faulty production ESX server and delete the node server. Server deleted and moved to warm cache. <br/><a href="/dashboard/jobdesc.jsp?job=FaultyESXMigrationJob">Job Design FaultyESXMigrationJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttfixasset").popover({
                title: 'Fix Asset Model',
                content: 'Fix the Node Lom IP model in CMS to match the one on DHCP server. <br/><a href="/dashboard/jobdesc.jsp?job=FixNodeLomJob">Job Design FixNodeLomJob</a><br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttfixassetjob").popover({
                title: 'Fix Asset',
                content: 'Try to run remediation steps including fixlom, powcycle, preboot, reimage to fix the sw issue and file breakfix if there\'s hw issue.<br/><a href="/dashboard/jobdesc.jsp?job=FixAssetJob">Job Design FixAssetJob</a><br/>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttcloseactivefaults").popover({
                title: 'Close AHFDB Faults',
                content: 'Try to mark all sel logs scanned and close all existing faults in AHFDB. <br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttfixassetr").popover({
                title: 'Fix Asset Model Recursive',
                content: 'Fix the Node Lom IP model in CMS to match the one on DHCP server recursively. <br/><a href="/dashboard/jobdesc.jsp?job=FixNodeLomRecursiveJob">Job Design FixNodeLomRecursiveJob</a><br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttfixassetfd").popover({
                title: 'Fix Fault Domain',
                content: 'Recalculate fault domain and update in CMS. <br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#tthwdiagnostics").popover({
                title: 'Hardware Diagnostics',
                content: 'Run hardware diagnostics from miniOS',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#tthwvalidation").popover({
                title: 'Hardware Validation Test',
                content: 'Run hardware validation test from miniOS',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#tthwvalidationext").popover({
                title: 'Hardware Validation Test(Extended)',
                content: 'Run extended hardware validation test with whole day burnin from miniOS',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttjobs").popover({
                title: 'Jobs',
                content: 'Job history for this asset.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttesxmigrate").popover({
                title: 'Live ESX Migrate',
                content: 'Force migrate all the VMS off production ESX server. Server deleted and moved to warm cache. <br/><a href="/dashboard/jobdesc.jsp?job=FaultyESXMigrationJob">Job Design FaultyESXMigrationJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttmarkhealthy").popover({
                title: 'Mark Healthy',
                content: 'Run through diagnostic checks against the asset and mark the asset healthy based on the check result. No reboot is required. <br/><a href="/dashboard/jobdesc.jsp?job=HealthStatusJob">Job Design HealthStatusJob</a><br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttmarkhealthypxe").popover({
                title: 'Validate Health for Repaired Asset',
                content: 'Run through pxeboot, re-reigster and diagnostics to mark the asset healthy based on the check result. Only appliable for assets in Repaired State<br/><a href="/dashboard/jobdesc.jsp?job=HealthyAssetJob">Job Design HealthyAssetJob</a><br/><b>Server downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttmarkrepaired").popover({
                title: 'Mark Repaired Only',
                content: 'Mark the asset as repaired only. No validation will be performed.<br/><a href="/dashboard/jobdesc.jsp?job=MarkRepairedJob">Job Design MarkRepairedJob</a><br/><b>Server downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttmarkrepairedhealthypxe").popover({
                title: 'Mark Repaired/Validate Health',
                content: 'Mark repaired and run through pxeboot, re-reigster and diagnostics to mark the asest healthy based on the check result. <br/><a href="/dashboard/jobdesc.jsp?job=HealthyAssetJob">Job Design HealthyAssetJob</a><br/><b>Server downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttmodifystatus").popover({
                title: 'Modify Stratus (Health, Admin, Asset)',
                content: 'Change Health, Admin and Asset status. <br/><a href="/dashboard/jobdesc.jsp?job=ChangeStatusJob">Job Design ChangeStatusJob</a><br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttmaintenance").popover({
                title: 'Mark Hardware Maintenance',
                content: 'Change the Health status to Maintenance. <br/><a href="/dashboard/jobdesc.jsp?job=ChangeStatusJob">Job Design ChangeStatusJob</a><br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttreservedresource").popover({
                title: 'Modify Reserved Resource',
                content: 'Change the reserved resource attribute. <br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttmanagedby").popover({
                title: 'Modify ManagedBy',
                content: 'Change the managedBy attribute. <br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttsyncticket").popover({
                title: 'Sync Ticket',
                content: 'Sync the lastest tickets status. <br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttsetlomip").popover({
                title: 'Set LOM IP',
                content: 'Set the IP of LOM entity in CMS. <br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttsetsubstate").popover({
                title: 'Set Capacity Substate',
                content: 'Set the substate of asset in SNOW. <br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttnotifyasset").popover({
                title: 'Notify Asset Healthy',
                content: 'Hadoop node only feature. Notify Hadoop Robot the asset is recovered using the robot API. <br/><b>No downtime</b>.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpoweroff").popover({
                title: 'Poweroff Asset',
                content: 'Power off asset using BMC SPC api. <br/><a href="/dashboard/jobdesc.jsp?job=PoweroffJob">Job Design PoweroffJob</a>, </p>' +
                'Poweroff will be skipped if server is still pingable.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpoweron").popover({
                title: 'Poweron Asset',
                content: 'Power on asset using BMC SPC api. <br/><a href="/dashboard/jobdesc.jsp?job=PoweronJob">Job Design PoweronJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpowercycle").popover({
                title: 'Powercycle Asset',
                content: 'Run /dhcp/ilom_control -h <hostname> -a cycle through the dhcp server. <br/><a href="/dashboard/jobdesc.jsp?job=PowercycleJob">Job Design PowercycleJob</a>, </p>'+
                         'Powercycle will be skipped if server is still pingable.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttprovision").popover({
                title: 'Provision Compute',
                content: 'Run create compute payload through the Stratus API if there is no node server associate with it.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpxeboot").popover({
                title: 'PXE Boot',
                content: 'Run /dhcp/ilom_control -h <hostname> -a pxe through the dhcp server. <br/><a href="/dashboard/jobdesc.jsp?job=PXEBootJob">Job Design PXEBootJob</a><br/><b>Server downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpxereboot").popover({
                title: 'PXE Boot, then Reboot compute',
                content: 'Run /dhcp/ilom_control -h <hostname> -a pxe and /dhcp/ilom_control -h <hostname> -a reboot through the dhcp server. <br/><a href="/dashboard/jobdesc.jsp?job=PXERebootJob">Job Design PXERebootJob</a><br/><b>Server downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpxereregister").popover({
                title: 'PXE Boot/Re-register Asset',
                content: 'Run /dhcp/ilom_control -h <hostname> -a pxe and /dhcp/ilom_control -h <hostname> -a reboot through the dhcp server. and then re-run the MiniOS payload through the register asset flow. <br/><a href="/dashboard/jobdesc.jsp?job=PXEBootJob">Job Design PXEBootJob</a><br/><b>Server downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttreboot").popover({
                title: 'Reboot Server',
                content: 'Run /dhcp/ilom_control -h <hostname> -a reboot through the dhcp server. <br/><a href="/dashboard/jobdesc.jsp?job=RestartServerJob">Job Design RestartServerJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttreimage").popover({
                title: 'Reimage Baremetal',
                content: 'Run reimage payload through the stratus api with image profile, version, raid config options. <br/><a href="/dashboard/jobdesc.jsp?job=ReimageServerJob">Job Design ReimageServerJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttresetasset").popover({
                title: 'Reset Asset',
                content: 'Re-register the asest in stratus which will deletecompute, rollback compute, bootstrap and leave in warm cache. <br/><a href="/dashboard/jobdesc.jsp?job=ResetAssetJob">Job Design ResetAssetJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttresetesx").popover({
                title: 'Reset ESX',
                content: 'Reset the down ESX to a clean state which will run resetESX api in stratus. <br/><a href="/dashboard/jobdesc.jsp?job=ResetESXJob">Job Design ResetESXJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttrestricteddata").popover({
                title: 'Restricted Data Verification',
                content: 'Check if the asset holds any restricted data and show VPC if it does.',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpatchhv").popover({
                title: 'Patch C3 HV',
                content: 'Check the HV health and run a script on the HV to apply patch, through proctor APIs. <br/><a href="/dashboard/jobdesc.jsp?job=PatchC3HypervisorJob">Job Design PatchC3HypervisorJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttpatchhost").popover({
                title: 'Patch Host',
                content: 'Check the host health and run a script on the host to apply patch, through proctor APIs. <br/><a href="/dashboard/jobdesc.jsp?job=PatchingJob">Job Design PatchingJob</a>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#tttestvm").popover({
                title: 'Test VM',
                content: 'Create and then delete a test VM on a ESX server. <br/><a href="/dashboard/jobdesc.jsp?job=TestVMJob">Job Design TestVMJob</a><br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttunbootstrap").popover({
                title: 'Unbootstrap Asset',
                content: 'Unbootstrap asset to clean dhcp, dns, CMS data, as well as reserved resource and faulty domain. This is only used when decomission. <br/><a href="/dashboard/jobdesc.jsp?job=UnbootstrapJob">Job Design UnbootstrapJob</a><br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttvalidatesku").popover({
                title: 'Validate SKU',
                content: 'Compare SKU model with miniOS payload  to check hardware model, CPU, network interface, BMC version, BIOS version and raid configure. <br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
            $("#ttvalidatenetwork").popover({
                title: 'Validate Network Config',
                content: 'Compare netdb, CMS (populated from miniOS) to check whether the network information is consistent. <br/><b>No downtime</b>',
                html: true,
                trigger: 'hover',
                template: '<div class="popover" role="tooltip" style="width: 500px;"><div class="arrow"></div><h3 class="popover-title"></h3><div class="popover-content"><div class="data-content"></div></div></div>'
            });
        });
        
    </script>
<% } %>
