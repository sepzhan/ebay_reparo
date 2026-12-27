<%@page import="com.ebay.esf.org.apache.jasper.tagplugins.jstl.core.Redirect"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil" %>
<%@page import="com.ebay.cloud.reparo.cloudnative.CloudNativeRackManager.CloudNativeTagType" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@page import="com.ebay.cloud.reparo.stateserver.Validator" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="java.util.Set" %>
<%@page import="java.util.List" %>
<%@page import="java.util.Collections" %>
<%@page import="org.apache.commons.lang.StringUtils" %>

<%
if (pageContext.getAttribute("rack") != null) {
    Entity crack = (Entity)pageContext.getAttribute("rack");
    List<Entity> switchs = crack.getChildren("switchlabels");
    String sLabels = "";
    if(switchs!=null){
	    for (Entity e: switchs){
	    	sLabels+=(e.getName()+",");
	    }
	    if(StringUtils.endsWith(sLabels, ",")){
	    	sLabels = sLabels.substring(0, sLabels.length()-1);
	    }
    }
    boolean cstratusrack = Validator.isStratusRack(crack.get(StateConstants.OWNER)) &&
        !StateServerUtil.isRackBlacklisted(crack.getName());
    boolean ironicrack = Validator.isIronicRack(crack.get(StateConstants.OWNER)) &&
            !StateServerUtil.isRackBlacklisted(crack.getName());
    
    // allAvailabilityZones
    Set<String> allAZs = null;
    if (pageContext.getAttribute("allAvailabilityZones") != null) {
    	allAZs = (Set<String>)pageContext.getAttribute("allAvailabilityZones");
    } else {
    	allAZs = StateServer.getInstance().getAllAvailabilityZones();
    }
    boolean csupportedaz = Validator.supportedAvailabilityZone(crack.getName(), allAZs);

    String divId = crack.getName().replaceAll(":", "_");
    String isCloudNative = crack.get(StateConstants.CLOUD_NATIVE);
    String isCloudRack = crack.get(StateConstants.CLOUD_RACK);
    
    String hCloudNativeStatus = crack.get(StateConstants.CLOUD_NATIVE_STATUS);
    Boolean hIsPredefinedCloudNative = StringUtils.equalsIgnoreCase(hCloudNativeStatus, CloudNativeTagType.PREDEFINEDCLOUDNATIVE.name());

    Boolean isRackBootstrapped = (crack.contains("managed") && (Integer.parseInt(crack.get("managed")) > 0));
    String fromPage = "";
    if(pageContext.getAttribute("fromPage") != null) {
    	fromPage = StringUtils.defaultString((String)pageContext.getAttribute("fromPage"));
    }

%>
    <div class="navcog"><ul class="nav nav-list">
        <li class="dropdown" id="<%=crack.getName()%>">
        <a class="btn dropdown-toggle" data-toggle="dropdown" href="#<%=crack.getName()%>">
        <i class="icon-cog"></i> <b class="caret"></b></a>
        <ul class="dropdown-menu">
        <li><a target=_blank href="<%=PaasContext.getProperty("cms.rest.uri")%>/search?query=<%=crack.getName()%>">CMS Browser</a></li>
		<% if (cstratusrack && csupportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <li><a href="#fixfd-<%=divId%>" data-toggle="modal">Recalculate Fault Domains</a></li>
		<% } %>
        <li><a href="/reparo/jobs/<%=ServletUtils.urlEncode(crack.getName())%>">Jobs</a></li>
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <li><a href="/reparo/racks/<%=ServletUtils.urlEncode(crack.getName())%>?page=/dashboard/rackstatus.jsp">Modify Health Status</a></li>
        <% } %>
        <% if (cstratusrack && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <li><a href="#rr-<%=divId%>" data-toggle="modal">Modify Reserved Resource</a></li>
        <% } %>
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <li><a href="#mm-<%=divId%>" data-toggle="modal">Modify ManagedBy</a></li>
        <% } %>
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
        	<li><a href="#sns-<%=divId%>" data-toggle="modal">Switch NOS Sync</a></li>            
        <% } %>
        <% if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <li><a href="/reparo/racks/networkdetails/<%=ServletUtils.urlEncode(crack.getName())%>">Network Details</a></li>
        <% } %>
        <li><a target=_blank href="<%=PaasContext.getProperty("odb.rest.uri")%>/search.do?query=<%=crack.getName()%>">ODB Browser</a></li>
        <% if (csupportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <li><a onclick="return confirm('PXEBoot all the assets inside the rack? Make sure there are no node servers for all the assets.');" href="/reparo/racks/pxeboot/<%=ServletUtils.urlEncode(crack.getName())%>">PXEBoot Rack</a></li>
        <% } %>
        <% if (csupportedaz && "true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
            <% if ("0".equals(crack.get("used"))) { %>
                <li><a href="#decom-<%=divId%>" data-toggle="modal">Unbootstrap Rack</a></li>
            <% } else { %>
                <li class="disabled">Unbootstrap Rack</li>
            <% } %>
        <% } %>
        <% if (csupportedaz) { %>
            <li><a href="#vrj-<%=divId%>" data-toggle="modal">Validate Rack</a></li>
        <% } %>
        <% if (cstratusrack && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
            <li><a href="/reparo/racks/ironicform/<%=ServletUtils.urlEncode(crack.getName())%>">Register to Ironic</a></li>
        <% } %>
        <% if (ironicrack && "true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
            <li><a href="#deironic-<%=divId%>" data-toggle="modal">Deregister from Ironic</a></li>
        <% } %>
        
        <li role="presentation" class="divider"></li>
        <% if (csupportedaz && "true".equals(isCloudRack) && "false".equals(isCloudNative)) { %>
            <li><a href="#cloudnativemark-<%=divId%>" data-toggle="modal">Register to Cloud Native</a></li>
        <% } else if (csupportedaz && "true".equals(isCloudRack) && "true".equals(isCloudNative)) { %>
            <li><a href="#cloudnativeunmark-<%=divId%>" data-toggle="modal">Deregister from Cloud Native</a></li>
            <li><a href="#cloudnativeupdate-<%=divId%>" data-toggle="modal">Update Cloud Native Registration</a></li>
        <% } else { %>
        	<li class="disabled">Register to Cloud Native</li>
        <% }%>
        
        <% if(!StringUtils.equalsIgnoreCase(fromPage, "/racks")) { %>
        <% } %>
        
        <li role="presentation" class="divider"></li>
	        <% if (csupportedaz && !isRackBootstrapped && !hIsPredefinedCloudNative) { %>
	            <li><a href="#cloudnativepredefine-<%=divId%>" data-toggle="modal">Predefine as Cloud Native</a></li>
	        <% } else if (csupportedaz && hIsPredefinedCloudNative) { %>
	            <li><a href="#cloudnativeunpredefine-<%=divId%>" data-toggle="modal">Remove from Predefined Cloud Native</a></li>
	        <% } else {%>
	            <li class="disabled">Predefine as Cloud Native</li>
	    <% }%>
        
        </ul></li>
    </ul></div>

    <div class="modal fade hide" id="vrj-<%=divId%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Validate <%=crack.getName()%></h3>
        </div>
        <div class="modal-body">
        <form id="vrj-form" method="POST" action="/reparo/racks/validate/<%=ServletUtils.urlEncode(crack.getName())%>">
        <b>Rack Profile</b> (optional)<br/>
        <input type="text" name="rackProfile" class="input-xxlarge" placeholder="P1G2" value="">
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Validate Rack">
        </div>
        </form>
    </div>

    <div class="modal fade hide" id="rr-<%=divId%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Changed Reserved Resource</h3>
        </div>
        <div class="modal-body">
        <form id="rr-form" method="POST" enctype="multipart/form-data">
        <input id="rr-rackid" type="hidden" name="rackid" value="<%=crack.getName()%>">
        <select id="rr-name" name="reservedresource">
        <% 
        EntityResult rrs = null;
        if (pageContext.getAttribute("reservedResources") != null) {
        	rrs = (EntityResult)pageContext.getAttribute("reservedResources");
        } else {
        	rrs = StateServer.getInstance().getAllReservedResources(StateServer.SOURCE.DEFAULT);
        	Collections.sort(rrs.getResult());
        }
        for (Entity rr: rrs.getResult()) { %>
            <option value="<%=rr.getName()%>" <% if (rr.getName().equals(crack.get(StateConstants.RESERVED_RESOURCE))) { out.write("selected"); } %>><%=rr.getName()%></option>
        <% } %>
        </select>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="reservedResource()">Update</a>
        </div>
    </div>
    
    
    <div class="modal fade hide" id="mm-<%=divId%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Changed ManagedBy</h3>
        </div>
        <div class="modal-body">
        <form id="mm-form" method="POST" enctype="multipart/form-data">
        <input id="mm-rackid" type="hidden" name="rackid" value="<%=crack.getName()%>">
        <select id="mm-name" name="managedby">                 
	        <option value="stratusrack" <% if ("stratusrack".equals(crack.get(StateConstants.MANAGEDBY))) { out.write("selected"); } %>>stratus</option>
	        <option value="ironic" <% if ("ironic".equals(crack.get(StateConstants.MANAGEDBY))) { out.write("selected"); } %>>ironic</option>
	        <option value="tess" <% if ("tess".equals(crack.get(StateConstants.MANAGEDBY))) { out.write("selected"); } %>>tess</option>          
        </select>
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="managedBy()">Update</a>
        </div>
    </div>
    
    <div class="modal fade hide" id="sns-<%=divId%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Switch Nos Sync</h3>
        </div>
        <div class="modal-body">
        <form id="sns-form" method="POST" enctype="multipart/form-data">
        <input id="sns-rackid" type="hidden" name="rackid" value="<%=crack.getName()%>">
        <input id="sns-switches" name="slabels" value="<%=sLabels%>" style="width: 95%;">        
        </form>
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <a href="#" class="btn btn-primary" onClick="switchNosSync()">Sync</a>
        </div>
    </div>

    <div class="modal fade hide" id="decom-<%=divId%>">
        <div class="modal-header">
        <a class="close" data-dismiss="modal">&times;</a>
        <h3>Unbootstrap Rack: <%=crack.getName()%></h3>
        </div>
        <div class="modal-body">
        <form id="d-form" method="POST" action="/reparo/bootstrap/unbootstrap/<%=crack.getName()%>"
            onsubmit="if($('#reason-<%=divId%>').val() == '') {alert('Please enter decom reason');return false}">
        <div class="checkbox">
            <label>
            <input type="checkbox" name="openticket" value="true"> <b>Create DECOM Trace Ticket On Success</b>
            </label>
        </div>
        <table>
        <tr>
        <td><b>Disposition</b></td> <td>
        <select id="disposition" name="disposition">
        	    <option value="Dispose">Dispose</option>
        	    <option value="Lease Return">Lease Return</option>
        	    <option value="Re-Purpose">Re-Purpose</option>
        	    <option value="Trade-in">Trade-in</option>
        	    <option value="Other (return to stock)">Other (return to stock)</option>
        	    <option value="Relocate (No Disk Scrub)">Relocate (No Disk Scrub)</option>
        </select>
        </td></tr>
        </table>
        <div class="checkbox">
        	<label>
       		<input type="checkbox" name="scrub" value="true"> <b>Scrub Assets</b>
        	</label>
        </div>
        <input id="reason-<%=divId%>" type="text" class="input-xxlarge" placeholder="Decom Reason" name="reason" value="">
        </div>
        <div class="modal-footer">
        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
        <input class="btn btn-primary" type="submit" value="Decom">
        </div>
        </form>
    </div>
    
	<div class="modal fade hide" id="fixfd-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h3>Fix Fault Domains For Rack: <%=crack.getName()%></h3>
	        </div>
	        <div class="modal-body">
		        <form id="b-form" method="POST" action="/reparo/racks/fixfaultdomain/<%=crack.getName()%>" >
		        <input type="checkbox" name="dryrun" value="checked" checked>   Dry run - Will not update it in CMS/ODB<br>
			        <div class="modal-footer">
				        <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				        <input class="btn btn-primary" type="submit" value="Fix Fault Domains">
			        </div>
		        </form>
	        </div>
	 </div>

	<div class="modal fade hide" id="deironic-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h3>Deregister <%=crack.getName()%></h3>
	        </div>
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>All the assets will be removed from Ironic service, are you sure?</span>
		        <form id="i-form" method="POST" action="/reparo/racks/deironic/<%=crack.getName()%>">
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Deregister">
		        </form>
			</div>
	 </div>
	 
	 <div class="modal fade hide" id="cloudnativemark-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h4>Register to Cloud Native - <%=crack.getName()%></h4>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/rack/<%=crack.getName()%>/CLOUDNATIVE?page=<%=fromPage%>">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This rack will be registered to Cloud Native, are you sure?</span>
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Register">
			</div>
			</form>
	 </div>
	 
	 <div class="modal fade hide" id="cloudnativeupdate-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h4>Update Cloud Native - <%=crack.getName()%></h4>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/rack/<%=crack.getName()%>/CLOUDNATIVE?page=<%=fromPage%>">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This rack cloud native information will be updated, are you sure?</span>
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Update">
			</div>
			</form>
	 </div>
	 
	 <div class="modal fade hide" id="cloudnativeunmark-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>

		        <h4>Deregister from Cloud Native - <%=crack.getName()%></h4>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/rack/<%=crack.getName()%>/UNCLOUDNATIVE?page=<%=fromPage%>">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This rack will be deregistered from Cloud Native, are you sure?</span>
		        
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Deregister">
			</div>
			 </form>
	 </div>
	 
	 <div class="modal fade hide" id="cloudnativepredefine-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h4>Predefine as Cloud Native - <%=crack.getName()%></h4>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/rack/<%=crack.getName()%>/PREDEFINEDCLOUDNATIVE?page=<%=fromPage%>">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This rack will be predefined as Cloud Native, are you sure?</span>
		        
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Predefine">
			</div>
			 </form>
	 </div>
	 
	 <div class="modal fade hide" id="cloudnativeunpredefine-<%=divId%>">
	        <div class="modal-header">
		        <a class="close" data-dismiss="modal">&times;</a>
		        <h4>Remove from Predefined Cloud Native Racks - <%=crack.getName()%></h4>
	        </div>
	        <form id="i-form" method="POST" action="/reparo/v2/cloudnative/rack/<%=crack.getName()%>/UNPREDEFINEDCLOUDNATIVE?page=<%=fromPage%>">
	        <div class="modal-body">
	            <i class="icon-bell"></i>
	            <span>This rack will be removed from Predefined Cloud Native racks, are you sure?</span>
	        </div>
			<div class="modal-footer">
				    <a href="#" class="btn" data-dismiss="modal">Cancel</a>
				    <input class="btn btn-primary" type="submit" value="Remove">
			</div>
			 </form>
	 </div>

    <script type="text/javascript">
        function updateCB(ss, method) {
            if (ss.JSON.status !== undefined && ss.JSON.status.status == "OK") {
                handleSuccess(ss.JSON.status.message);
            }
        }
        function reservedResource() {
            $('#rr-<%=divId%>').modal('hide');
            handleSuccess("Modifying Reserved Resource, please wait one moment...");
            SS.call("racks/reservedresource",
                {   'rackid': $('#rr-rackid').val(),
                    'reservedresource': $('#rr-name option:selected').val() },
                updateCB);
        }
        function managedBy() {
            $('#mm-<%=divId%>').modal('hide');
            handleSuccess("Modifying ManagedBy, please wait one moment...");
            SS.call("racks/managedby",
                {   'rackid': $('#mm-rackid').val(),
                    'managedby': $('#mm-name option:selected').val() },
                updateCB);
        }
        function switchNosSync() {
            $('#sns-<%=divId%>').modal('hide');
            handleSuccess("Syncing with NOS, please wait one moment...");
            SS.call("racks/switchsync",
                {   'rackid': $('#sns-rackid').val(),
                    'switches': $('#sns-switches').val() },
                updateCB);
        }
    </script>
<% } %>

