<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@ page import="com.ebay.cloud.reparo.nova.PhantomManager" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="phantom" />
</jsp:include>

<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result != null) {
    Entity metadata = result.getMetadata();
    Entity entity = result.getSingle();
    Entity capacity = entity.hasSingleChild("capacity") ? entity.getSingleChild("capacity") : null;
    List<String> metrics = new ArrayList<String>();
    if (capacity != null) {
        for (String key: capacity.getKeys()) {
            metrics.add(key);
        }
        Collections.sort(metrics);
    }
    pageContext.setAttribute("az", entity);
    pageContext.setAttribute("messages", entity.getChildren("messages"));
    pageContext.setAttribute("azCellMap", PhantomManager.getInstance().getPhantomSupportedAZ());
%>
    <div class="span11" style="margin:4px">
    <%@include file="helpers/azheader.jsp"%>
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i> Add Capacity 
        </div>
        
        <div class="box-table"><div class="content-inner">
        
        <br/>
        <form method="POST" action="/reparo/phantom/addcapacity" 
        	onsubmit= "if($('#count').val() < <%=PaasContext.getIntProperty("reparo.capadd.min",5)%>) {alert('Adding small amount of hypervisors could cause hot spot in C3! Please add atleast <%=PaasContext.getIntProperty("reparo.capadd.min",5)%> hypervisors.');return false}">
        <table border=0 cellpadding=2 cellspacing=2>
        
        <tr valign=top><td><b>Count</b>
        <a href="#" id="countPop" rel="popover" data-content="The number of hypervisors to be onboarded." data-original-title="Count"><i class="icon-question-sign"></i></a></td><td>
           <input id="count" type="text" name="count" placeholder="Enter the count" required>
        </td></tr>
        
        <tr valign=top> <td><b>AZ</b>
        <a href="#" id="AZPop" rel="popover" data-content="The AZ in which hypervisors should be onboarded." data-original-title="Availability Zone"><i class="icon-question-sign"></i></a></td><td>
           <select name="availabilityzone" onChange="populateCells(this);">
	       <% Map<String,List<String>> map = (Map<String,List<String>>)pageContext.getAttribute("azCellMap");
	       for (Map.Entry<String,List<String>> entry : map.entrySet()){
				String azname = entry.getKey(); %>
	           <option value="<%=azname%>" <% if (azname.equals(entity.getName())) { out.write("selected"); } %>><%=azname%></option>
	       <% } %>
           </select>
        </td></tr>
        
        <tr valign=top><td><b>Cell</b>
        <a href="#" id="cellPop" rel="popover" data-content="Cell to which the hypervisors have to be onboarded." data-original-title="Cell"><i class="icon-question-sign"></i></a></td><td>
            <select id="cellOptions" name="cell">
            <% List<String> arlCells = map.get(entity.getName());
            for (int i = 0; i < arlCells.size(); i++){ %>
		       <option value="<%=arlCells.get(i)%>"><%=arlCells.get(i) %></option>
	      <%	} %>
            </select>
            </td></tr>
        
        <tr valign=top><td><b>VPC</b>
        <a href="#" id="vpcPop" rel="popover" data-content="The vpc name to which the hosts have to be onboarded." data-original-title="VPC"><i class="icon-question-sign"></i></a></td><td>
            <select name="vpc">
            <% for (String vpcType : PaasContext.getListProperty("phantom.capadd.vpcs")) { %>
            	<option value="<%=vpcType%>"><%=vpcType %></option>
       		<% } %>
            </select>
            </td></tr>
        
        <tr valign=top><td><b>Flavor</b>
        <a href="#" id="flavorPop" rel="popover" data-content="The flavor of hypervisor." data-original-title="Flavor"><i class="icon-question-sign"></i></a></td><td>
            <select name="flavor">
             <% for (String flavor : PaasContext.getListProperty("phantom.capadd.flavors")) { %>
            	<option value="<%=flavor%>"><%=flavor %></option>
       		 <% } %>
            </select>
            &nbsp;
            <a id="link" onclick="toggleTable();">Flavor-Sku Mapping</a>
            &nbsp;
            <table border=1 align="right" id="mapTable" style="display:none;">
            <% Map<String, String> fsmap = PhantomManager.getInstance().getFlavorSkuMapping();  
            for (Object key : fsmap.keySet()) { %>
            	<tr>
  	          	<td><%=key.toString()%></td>
  	          	<td><%=fsmap.get(key)%></td>
         		</tr>
    		<%}%>
        	</table>
            </td></tr>
         <% if(PaasContext.getBooleanProperty("phantom.capadd.additions.enable", false)) { %>
          <tr valign=top><td><b>Provisioning Method</b>
        	<a href="#" id="methodPop" rel="popover" data-content="Bare-metal provisioning method." data-original-title="Method"><i class="icon-question-sign"></i></a></td><td>
            <select name="method">
             <% for (String method : PaasContext.getListProperty("phantom.capadd.provisioning.methods")) { %>
            	 <option value="<%=method%>" <% if (method.equals("IAAS")) { out.write("selected"); } %>><%=method%></option>
       		 <% } %>
            </select>
            </td></tr>
        <tr valign=top><td><b>SKU</b>
        <a href="#" id="skuPop" rel="popover" data-content="Sku is required for ironic provisioning, optional for IAAS provisioning." data-original-title="Sku"><i class="icon-question-sign"></i></a></td><td>
            <select name="sku">
             <% for (String sku : PaasContext.getListProperty("phantom.capadd.skus")) { %>
            	<option value="<%=sku%>"><%=sku %></option>
       		 <% } %>
            </select>
        </td> </tr>  
		<tr valign=top><td><b>Assets </b>
		<a href="#" id="assetsPop" rel="popover" data-content="Assets for bare-metal provisioning. Ignores cap add count if assets are passed." data-original-title="Assets"><i class="icon-question-sign"></i></a>&nbsp;<a href="/dashboard/tools/assetsselection.jsp">select</a></td><td>          
            <textarea name="assets" class="span10" rows="15" placeholder="NOTE: Ignores cap add count specified above if assets are passed. Ex: ASSET00999999,ASSET00999998 " style="width: 500px;"></textarea>
            </td></tr>
           <%} %>
        <tr valign=top><td><b>Rack</b>
        <a href="#" id="rackPop" rel="popover" data-content="The rack to be provisioned." data-original-title="Rack"><i class="icon-question-sign"></i></a></td><td>
           <input id="rack" type="text" name="rack" placeholder="LVS:LVS01:01-400:14:03">
        </td></tr>
        <tr valign=top><td><b>Hosts </b>
		<a href="#" id="hostsPop" rel="popover" data-content="Hosts to be provisioned. Ignores cap add count and rack if hosts are provided." data-original-title="Hosts"><i class="icon-question-sign"></i></a></td><td>
           <textarea name="hosts" class="span10" rows="15" placeholder="slx05c-9vnh.stratus.slc.ebay.com, slx05c-9yzg.stratus.slc.ebay.com" style="width: 500px;"></textarea>
        </td></tr>
        
        <% if(PaasContext.getBooleanProperty("phantom.capadd.osprofile.enable", false)) { %>
          <tr valign=top>
          	<td><b>Os Profile</b>
            	<input id="osprofile" type="text" name="osprofile" placeholder="The latest os profile will be adopted if it is not specified.">
            </td>
          	<td><b>Version</b>
           		<input id="profilever" type="text" name="profilever" placeholder="The latest os version will be adopted if you don't specify the os profile.">
        	</td>
          </tr>
        <% } %>
            
        </table>
        <input class="btn btn-primary" style="position:relative;top:10px;width:180px" type="submit" value="Submit">
        </form>
        </div></div>
    </div>
<% } %>
</div>

<script type="text/javascript" language="JavaScript">

//function to populate cell-ids based on az selected.Based on the azname, options are recreated for cellids
function populateCells(selectObj){
	var optionSelected = selectObj.options[selectObj.selectedIndex].text;
	var cellOptionsObj = document.getElementById('cellOptions');
	cellOptionsObj.options.length = 0;
	<% Map<String,List<String>> azMap = (Map<String,List<String>>)pageContext.getAttribute("azCellMap");

    for (Map.Entry<String,List<String>> entry : azMap.entrySet()){
		String azname = entry.getKey(); %>
		if (optionSelected == "<%=azname%>"){
			<%List<String> arlCells = azMap.get(azname);
			for (int i = 0; i < arlCells.size(); i++){ %>
		      cellOptionsObj.options[<%=i%>] = new Option ("<%=arlCells.get(i)%>", "<%=arlCells.get(i)%>");
	      <% } %>
	    }
   <% } %>
}</script>


<script type="text/javascript">
	function toggleTable() {
	    var mTable = document.getElementById("mapTable");
	    mTable.style.display = (mTable.style.display == "table") ? "none" : "table";
	}
</script>


<%@include file="../../apifooter.jsp"%>
