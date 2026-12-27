<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.HashMap" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="java.util.Map"%>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="net.sf.json.JSONArray" %>
<%@include file="../header.jsp"%>
<jsp:include page="navbar.jsp">
    <jsp:param name="header" value="apps" />
</jsp:include>
<div class="resultdata">
<%
JSONArray jarray = null;
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
String encodedAppid = URLEncoder.encode(it.getId(), "UTF-8");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
if (result == null) {
%>
    No Data Found.
<% } else { %>
   <h4>Flexup Capacity</h4> 
    <table id="minimalist" border="0" cellpadding="4" cellspacing="4">  
	<thead><tr valign="top"><th>Starting Instances</th><th>Data Center</th><th></th><th>Ending Total Instances</th></tr></thead>
	<%  
		
		HashMap<String, Integer> m_datacenters = new HashMap<String, Integer>();
		Integer i;
		for (Entity entity : result.getResult()) { 
		    i = m_datacenters.get(entity.get("datacenter"));
            if (i == null) {
                i = Integer.valueOf(1);
            } else {
                i++;
            }
            m_datacenters.put(entity.get("datacenter"), i);
		}		

		jarray = JSONArray.fromObject(m_datacenters);
		for (Map.Entry<String, Integer> e : m_datacenters.entrySet()) {
		    String sliderid = e.getKey()+"-slider";
		    String totalInstances = "totInstance-"+e.getKey()+"-slider";
    %>			
				<tr>
					<td style="text-align:center;"><%=e.getValue() %></td>
					<td><%=e.getKey() %></td>
					<td class="customSlider" id="<%= sliderid %>"></td>
					<td><input type="text" name="flexupCount" id="<%= totalInstances %>" name="totInstances" value="<%=e.getValue() %>" style="width:60px;text-align:center;"></td>
				</tr>
			
		<% } %>
		<tr><td>
			<label>
       			<input type="checkbox" id = "isopenstratus" name="isopenstratus" value="true"> <b>Flexup with Openstratus</b>
        	</label>
		</td></tr>
		<tr><td>
   		<a class="btn btn-info" id="confirmFlexup" href="#">Confirm Flexup</a></td>
   		</tr>
	</table>
</div>
 <% } %>

<script>
$(function() {
	var keys = $.parseJSON('<%=jarray%>') ;
	var dcArray = [];
		for(var i=0; i< keys.length; i++) {
			var entry = keys[i];
			var name='';
			var count = 0;
			for (name in entry) {
				dcArray[count] = name;
				count++;
				$( "#"+name+"-slider" ).slider({
		              orientation: "horizontal",
		              range: "min",
		              min:1,
		              max: parseInt(entry[name]) + 9,
		              slide: function (evt, ui) {
		                     if(ui.value < entry[name]){
		                    	 return false;
		                     } else {
		                    	 $("#totInstance-"+this.id).val(ui.value);
		                     }
		                   	 
		              }
		         });
				
				$( "#"+name+"-slider" ).slider( "value", entry[name] );
                
                $("#totInstance-"+name+"-slider").bind('mouseout', function(e) {
                	var dcKey = this.id.split("-");
                	if($(this).val() >= entry[name]) {
                		$( "#"+dcKey[1]+"-slider" ).slider( "value", $(this).val() );
                	} else {	
                		$(this).val(entry[name]);
                	}
                	
                }); 
			}
			
		}  
		
		
		
	$("#confirmFlexup").click(function() {
		var flexupArray = [];
		for(var i=0; i< dcArray.length; i++) {
			var entry = dcArray[i];
			flexupArray[i] = $("#totInstance-"+entry+"-slider").val();
		}
		var isopenstratus = $("#isopenstratus").is(':checked'); 
		var url = "/reparo/applicationServices/flexup/<%=encodedAppid%>?datacenters="+dcArray.toString()+"&flexupcount="+flexupArray.toString()+"&isopenstratus="+isopenstratus;
		window.location.href= url;
	});
});


</script>
<%@include file="../apifooter.jsp"%>
