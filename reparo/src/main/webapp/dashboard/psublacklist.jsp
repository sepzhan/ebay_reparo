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
    <jsp:param name="header" value="tools" />
</jsp:include>

    
    
<script type="text/javascript">

	$( document ).ready(function() {
		$("#startdate").datepicker({ dateFormat: 'mm/dd/yy' });
		$("#enddate").datepicker({ dateFormat: 'mm/dd/yy' });
		
		<%	    
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
    	%>
		});
    
	function deleteRule(id){
		if(!confirm('Are you sure want to delete this record?')){
			return;
		}
    	$.ajax({
            type:"POST",
            url :"/reparo/v2/heatmap/psublacklist/delete",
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
            url :"/reparo/v2/heatmap/psublacklist/flipstatus",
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
 <br/><font size='3'><b>PSU Alert Blacklist</b></font><br/><br/>
  <form method="POST" action="/reparo/v2/heatmap/psublacklist/add" onsubmit="return true;">      
  <table border=0 cellpadding=2 cellspacing=2>

    <tr valign=top>
    
	<td nowrap width="3%"><b><font size='2'>&nbsp;&nbsp;&nbsp;Targets</font>&nbsp;</b></td><td colspan='9' width="90%">       
    <textarea name="targets" id="targets" class="span10" rows="15" placeholder="SLC:SLC02:01-177:01:20, ASSET00999998" style="width: 1000px;" required></textarea> </td>	
	</tr>
	<tr valign=top>
	<td nowrap width="3%"><b><font size='2'>&nbsp;&nbsp;&nbsp;Type</font>&nbsp;</b></td><td width="15%">
    <select id="type" name="type">
		<option value="0" selected>Power Maintenance</option>
		<option value="1" >False Positive Sensor Error</option>		
	</select> </td>
	 
    <td nowrap width="5%"><b><font size='2'>&nbsp;&nbsp;&nbsp;Start Date</font>&nbsp;</b></td><td width="15%"><input type="text"  name="startdate" style="width:200px;margin:0;" id="startdate" required></td>
    <td nowrap width="5%"><b><font size='2'>&nbsp;&nbsp;&nbsp;End Date</font>&nbsp;</b></td><td width="15%"><input type="text"  name="enddate"  style="width:200px;margin:0;" id="enddate" required></td>
    
    <td nowrap width="5%"><b><font size='2'>&nbsp;&nbsp;&nbsp;Comment</font>&nbsp;</b></td><td width="15%"><input type="text"  name="comment"  style="width:200px;margin:0;" id="comment" ></td>
    
	
    <td  align="right" width="5%"><input class="btn btn-primary" type="submit" value="Add"></td>
    </tr>
  </table>
  </form>       

<%

if(it!=null && it.getResult()!=null){ %>
<hr>
	<table id="sTable" class="tablesorter table table-striped table-condensed" border=0 style="width:100%">
			<tbody style="display:block;height:2000px;overflow-y:auto;overflow-x:hidden;">
			<tr>
				<th style="width:45%;">Targets</th><th style="width:10%;">Type</th>
	    		<th style="width:10%;">Start Date</th><th style="width:10%;">End Date</th><th style="width:10%;">Comment</th><th style="width:5%;">Creator</th><th style="width:5%;">Enabled</th><th style="width:5%;">Delete</th>
	    	</tr>
	        
		    <%	    
		    	for (Entity search : it.getResult().getResult()) {		       	
		        pageContext.setAttribute("entity", search);
		    %>
	        <tr valign=top id="tr_rule_<%=search.get("id")%>">	        
	        <td style="width:45%"><%=search.get("targets")%></td>
	        <td style="width:10%"><%=StringUtils.equals(search.get("type"),"0")?"Power Maintenance":"False Positive Sensor Error"%></td>
	        <td style="width:10%"><%=StringUtils.defaultString(search.get("startdate"))%></td>
	        <td style="width:10%"><%=StringUtils.defaultString(search.get("enddate"))%></td>
	        <td style="width:10%"><%=StringUtils.defaultString(search.get("comment"))%></td>
	        <td style="width:5%"><%=StringUtils.defaultString(search.get("userid"))%></td>	        
	        <td style="width:5%"><input style="margin-top: 0em;margin-bottom: 0em;" type="checkbox" onchange="saveExcuse('<%=search.get("id")%>',this.checked);" <%="1".equalsIgnoreCase(search.get("enabled"))?"checked":""%>/></td>
	        <td style="width:5%"><img src="/img/<%=PaasContext.getBuildId()%>/delete.png" onclick="deleteRule('<%=search.get("id")%>');" /></td>
	        </tr>
	    <%}%>
	</tbody></table>
<%}%>

    
    

<%@include file="../../apifooter.jsp"%>
