<%@page import="java.util.Map" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServer" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@page import="com.ebay.cloud.reparo.multisku.SKUHelper" %>
<%@page import="com.ebay.cloud.reparo.index.SearchIndex" %>
<%@page import="net.sf.json.JSONObject" %>


<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<script src="/js/splitview/bootstrap.min.js"></script>

<%@include file="../../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="l1autoticketrules" />
</jsp:include>

    
    
<script type="text/javascript">

	$( document ).ready(function() {
		<%	    
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
    	%>
		});
    
	function deleteRule(id){
		if(!confirm('Are you sure want to delete this rule?')){
			return;
		}
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/delete",
            data: JSON.stringify({'id':id}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
            		var row = document.getElementById("tr_rule_"+id);
            	    row.parentNode.removeChild(row);
                }else{
                	alert('delete failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
	}
	
	
	function deleteAssignee(id){
		if(!confirm('Are you sure want to delete this assignee?')){
			return;
		}
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/deleteassignee",
            data: JSON.stringify({'id':id}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
            		var row = document.getElementById("tr_assignee_"+id);
            	    row.parentNode.removeChild(row);
                }else{
                	alert('delete failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
	}
    	
    function saveExcuse(id, value){
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/flipstatus",
            data: JSON.stringify({'id':id,'status':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('flip enabled status failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
    	
    }
    function saveAssigneeExcuse(id, value){
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/flipassigneestatus",
            data: JSON.stringify({'id':id,'status':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('flip enabled status failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
    	
    }
    
    
    function saveAssigneeAvaDate(id, value){
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/saveavadate",
            data: JSON.stringify({'id':id,'value':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('save available date failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
    	
    }
    
    function saveAssigneeUnAvaDate(id, value){
    	$.ajax({
            type:"POST",
            url :"/reparo/lcmstatus/l1autoticketrules/saveunavadate",
            data: JSON.stringify({'id':id,'value':value}),
            contentType: "application/json",
            beforeSend:function(){
               
            },
            success:function(data){
            	if(data.status.statusCode == 200) {
                	
                }else{
                	alert('save unavailable date failed on id '+id);              	
                } 
            },
            complete: function(XMLHttpRequest, textStatus){
                
            },
            error: function(){
                
            }
         });	    	
    	
    }
    
    function validateForm() {
    	if($('#user_id').val() == '') {
			alert('Please enter user id');
			return false;
		}
    	if($('#region').val() == '') {
			alert('Please select region for the user');
			return false;
		}
		return true;
	}
</script>   
 

<%
String categories = "'CPU SKU: Count','CPU SKU: Model','CPU SKU: Other','CPU: CATERR/IERR','CPU: Other','CPU: Overtemp','Disk SKU: Logical Count','Disk SKU: Other','Disk SKU: Physical Count','Disk SKU: Total Size Mismatch','Disk: Other','Disk: Read or I/O Errors','Disk: SMART Short Self Test Failed','Disk: SMART Tripped','Fan: Fault','Fan: Other','Firmware SKU: BIOS Version','Firmware SKU: BMC Version','Firmware SKU: Raid Controller Version','Firmware: Chassis Version','Firmware: Other','Logical: CMS Issue','Logical: Imaging Failed','Logical: Network API Issue','Logical: OS Configuration Issue','Logical: Other','Logical: PXE to MiniOS Failed','Logical: Reparo Issue','Logical: SPC / DHCP Issue','Memory SKU: Other','Memory SKU: Total Memory','Memory: Corrected Errors Over Threshold','Memory: Other','Memory: Uncorrected Errors','Network: Cabling Issue','Network: Other','Network: Subnet Mismatch','Network: Throughput','Network: Unreachable via IPMI','Network: Unreachable via SSH','NIC SKU: Count','NIC SKU: Other','NIC SKU: Speed','NIC: Management Link Down','NIC: Other Link Down','NIC: Prod Link Down','NIC: RX/TX Errors','Other SKU: Mismatch','Other: Chassis Issue','Other: Environmental / Temperature Issue','Other: Hardware Issue','Other: Performance Testing Failed', 'Other: Underperforming', 'Other: Server Unstable','Other: User Specified','Ping: Management Unpingable','Ping: Other Unpingable','Ping: Prod Unpingable','Power: Cabling Issue','Power: Other','Power: Powered Down Unexpectedly','Power: Won't Power Off','Power: Won't Power On','PSU: Logicl Fault Detected','PSU: Other','PSU: Visual Fault Light','Raid SKU: Controller Model','Raid SKU: Raid Level','Raid: Configuration Issue','Raid: Controller Battery','Raid: Failed Cache Module','Raid: Other','Unknown'";
String[] categoryList = categories.split(",");

%>
	
 <b><br/>L1 Auto Ticketing Rules<br/><br/></b>
  <form method="POST" action="/reparo/lcmstatus/l1autoticketrules/add" onsubmit="return true;">      
  <table border=0 cellpadding=2 cellspacing=2>

    <tr id="search1" valign=top>
    
    <td nowrap><b>Fault Type&nbsp;</b></td><td width="15%">
        
        <select id="faulttype" name="faulttype" style="width:100px">		
		<option value="CPU">CPU</option>
		<option value="MEMORY">MEMORY</option>
		<option value="DISK">DISK</option>
		<option value="SKU">SKU</option>		
		</select> </td>
		
	<td><b>Vendor&nbsp;</b></td><td width="15%">       
    <select id="vendors" name="vendors" style="width:120px" multiple>		
		<option value="HYVE">HYVE</option>
		<option value="DELL">DELL</option>
		<option value="HP">HP</option>
		<option value="SUPERMICRO">SUPERMICRO</option>
		<option value="ALL" selected>ALL</option>
	</select> </td>	
	
	<td><b>SKU&nbsp;</b></td><td width="25%">
    <select id="sku" name="sku" style="width:200px" multiple>
		<%		
		SKUHelper helper = new SKUHelper();
		List<Entity> entities = helper.getAllSkuList();	
	    for (Entity sku : entities) {	    	
		%>
		<option value="<%=StringUtils.defaultString(sku.getName())%>"><%=StringUtils.defaultString(sku.getName())%></option>		
		<%} %>
		<option value="ALL" selected>ALL</option>
		
	</select> </td> 
	 
	<td nowrap><b>L1 Category&nbsp;</b></td><td width="20%">       
    <select id="l1category" name="l1category" style="width:200px">
    	<%	    	
		for (String category : categoryList) {
			category = category.trim().substring(1,category.length()-1);
		%>
		<option value="<%=category%>" <%if(StringUtils.equalsIgnoreCase(category, "unknown")){%>selected<%}%>><%=category%></option>		
		<%} %>
	</select> </td>
	
    <td><b>Keyword+</b></td><td width="10%"><input type="text"  name="keyword" value=""  style="width:100px;margin:0;" id="keyword"> </td>
    <td><b>Keyword-</b></td><td width="10%"><input type="text"  name="nokeyword" value=""  style="width:100px;margin:0;" id="nokeyword"> </td>
    
	
    <td  align="right" colspan="8" width="10%"><input class="btn btn-primary" type="submit" value="Add"></td>
    </tr>
  </table>
  </form>       

<%

if(it!=null && it.getResult()!=null){ %>
<hr>
	<table id="sTable" class="tablesorter table table-striped table-condensed" border=0 style="width:100%">
			<tbody style="display:block;height:2000px;overflow-y:auto;overflow-x:hidden;">
			<tr>
				<th style="width:10%;">Fault Type</th><th style="width:10%;">Vendor</th><th style="width:20%;">SKU</th>
	    		<th style="width:15%;">Contain Keyword</th><th style="width:15%;">Not Contain Keyword</th><th style="width:20%;">L1 Category</th><th style="width:5%;">Enabled</th><th style="width:5%;">Delete</th>
	    	</tr>
	        
		    <%	    
		    	for (Entity search : it.getResult().getResult()) {
		       	if(search!=null && !StringUtils.equals("rule", search.get("type"))){
		       		continue;
		       	}
		        pageContext.setAttribute("entity", search);
		    %>
	        <tr valign=top id="tr_rule_<%=search.get("id")%>">	        
	        <td style="width:10%"><%=search.get("fault_type")%></td>
	        <td style="width:10%"><%=StringUtils.defaultString(search.get("vendor_list"))%></td>
	        <td style="width:20%"><%=StringUtils.defaultString(search.get("sku_list"))%></td>        
	        <td style="width:15%"><%=StringUtils.defaultString(search.get("keyword"))%></td>
	        <td style="width:15%"><%=StringUtils.defaultString(search.get("nokeyword"))%></td>
	        <td style="width:20%"><%=StringUtils.defaultString(search.get("l1_subtype"))%></td>
	        <td style="width:5%"><input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=search.get("id")%>',this.checked);" <%="1".equalsIgnoreCase(search.get("enabled"))?"checked":""%>/></td>
	        <td style="width:5%"><img src="/img/<%=PaasContext.getBuildId()%>/delete.png" onclick="deleteRule('<%=search.get("id")%>');" /></td>
	        </tr>
	    <%}%>
	</tbody></table>
<%}%>

    
    

<%@include file="../../apifooter.jsp"%>
