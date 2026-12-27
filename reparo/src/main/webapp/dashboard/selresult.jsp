<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateConstants" %>
<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="com.ebay.cloud.reparo.util.LOG" %>
<%@page import="java.util.TreeSet" %>
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ?  null : it.getResult());
if(null == result){
	%>
	<div class="resultdata">
	<b>sel log not found<br/>
	 Note.Please search with assetid and sel error types
	</b>
	</div>
	
	<%
}else{
	String searchKeys = result.getMetadata().get("keywords");
	boolean detail = StringUtils.isBlank(result.getMetadata().get("detail")) ? false:true;
	String filter = it.getFilter();
	String resultType = result.getMetadata().get("resulttype");
	LOG.INFO(this,"result type "+resultType);
	com.google.gson.JsonParser jsonParser = new com.google.gson.JsonParser();
	%>
    <% if(detail) {
    	
      %>
      
 <div style="width: 100%;margin-top: 20px;">
  <table id="sTable" class="table table-condensed table-striped table-layout:fixed">
        	<tr><td>Asset</td><td>SKU</td><td>BMCVersion</td><td>BiosVersion</td><td>Ticket</td><td>SerialNumber</td><td>Rack</td><td>Manufacturer</td><td>ReserverResource</td><td>AccountLabel</td><td>Region</td></tr>
        	<% for(Entity entity : result.getResult()) { 
        		String ticket = entity.get(StateConstants.TICKET);
        		ticket = StringUtils.isBlank(ticket) ? "":ticket;
        		String htmlContent = "";
        		String items = entity.get(StateConstants.SEL_ITEMS);
        		com.google.gson.JsonArray selItems = jsonParser.parse(items).getAsJsonArray();
        		for(int i = 0 ; i < selItems.size() ; i++){
        			com.google.gson.JsonObject selObj = selItems.get(i).getAsJsonObject();
        			String message = selObj.get("status").getAsString();
        			String line = String.valueOf(i+1) +" | " +selObj.get("date").getAsString() + " | "+selObj.get("sensor").getAsString()+" | "+selObj.get("status").getAsString();
        			/* if(StringUtils.containsIgnoreCase(message, searchKeys)){
       				     line = "<span style='background-color: red'>"+line+"</span>";
       				} */
        			line = line+"<br>";
        			htmlContent+=line;
    			}
        		
        	%>
        	   <tr>
        	   <td><%=entity.getName()%></td>
        	   <td><%=entity.get(StateConstants.SKU) %></td>
        	   <td><%=entity.get(StateConstants.BMC_VERSION) %></td>
        	   <td><%=entity.get(StateConstants.BIOSVERSION) %></td>
        	   <td><%=ticket%></td>
        	   <td><%=entity.get(StateConstants.SERIAL) %></td>
        	   <td><%=entity.get(StateConstants.RACKID) %></td>
        	   <td><%=entity.get(StateConstants.MANUFACTURER) %></td>
        	   <td><%=entity.get(StateConstants.RESERVED_RESOURCE) %></td>
        	   <td><%=entity.get(StateConstants.ACCOUNT_LABEL) %></td>
        	   <td><%=entity.get(StateConstants.REGION) %></td>
        	   <%-- <td>
        	     <ul class="nav nav-list">
        	     <li class='dropdown'>
        	     	 <a class='btn dropdown-toggle' data-toggle='dropdown'><i class='icon-cog'></i> <b class='caret'></b></a>
	        	     <ul class='dropdown-menu pull-right'>
	        	       <li><a id="exportCsv" rel="popover" data-trigger="hover" data-toggle="modal" href="/reparo/v2/heatmap/selsearch/<%=searchKeys%>?filter=<%=filter%>&output=csv">ExportCsv</a></li>
	        	     </ul>
        	     </li>
        	     </ul>
        	   </td> --%>
        	   </tr>
        	   <% if(!StringUtils.equalsIgnoreCase(resultType,"0")) {%>
        	   <tr>
        	    <td colspan="2"></td>
        	    <td colspan="9"><%=htmlContent%></td>
        	   </tr>
        	   <%} %>
        	   
        	<%}%>
     </table>
</div>


         
    <%} else{ %>
    <div style="width: 100%">
    <span style="float:right;font-size:.8em">
        Total Assets: <%=result.getTotalScanned()%> &nbsp; &nbsp;
    </span>
    
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Region</b></td>
   <%
        Map<String, Integer> resourcemap = result.getMap(StateConstants.REGION, true, false);
        if (resourcemap != null) {
            TreeSet<String> sorted = new TreeSet(resourcemap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = resourcemap.get(key);
                num++;
                if (num > 10) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large"><%=count%></div></td>
<%
            }
        }
%>
    </tr></table>
    
     <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>SKU</b></td>
<%
        Map<String, Integer> computemap = result.getMap(StateConstants.SKU, true, false);
        if (computemap != null) {
            TreeSet<String> sorted = new TreeSet(computemap.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = computemap.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large"><%=count%></div></td>
<%
            }
        }
%>
    </tr></table>
    
    <table class="table table-condensed table-nonfluid"><tbody>
        <tr valign=top><td><b>Manufacturer</b></td>
<%
        Map<String, Integer> manufacturer = result.getMap(StateConstants.MANUFACTURER, true, false);
        if (manufacturer != null) {
            TreeSet<String> sorted = new TreeSet(manufacturer.keySet());
            int num = 0;
            for (String key : sorted) {
                Integer count = manufacturer.get(key);
                num++;
                if (num > 15) {
                    num = 1;
                %>
                    </tr><tr valign=top><td></td>
                <% } %>
                <td style="text-align:center"><b><%=key%></b><br/><div class="btn btn-large"><%=count%></div></td>
<%
            }
        }
%>
    </tr></table>
  <a href="#" id="export2" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:2px;">Download</a>
        	   
<div style="width: 100%">
  <table border=0 id="sTable" class="table table-condensed table-striped table-layout:fixed">
        	<tr><td id="nodownload1">Asset</td><td>SKU</td><td>BMCVersion</td><td>BiosVersion</td><td>Ticket</td><td>SerialNumber</td><td>Rack</td><td>Manufacturer</td><td>ReserverResource</td><td>AccountLabel</td><td>Region</td></tr>
        	<% for(Entity entity : result.getResult()) { 
        		String ticket = entity.get(StateConstants.TICKET);
        		ticket = StringUtils.isBlank(ticket) ? "":ticket;
        		String items = entity.get(StateConstants.SEL_ITEMS);
        		String htmlContent = "";
        		String totalSelCount = entity.get(StateConstants.SEL_ITEMS_COUNT);
        		com.google.gson.JsonArray selItems = null;
        		if(!StringUtils.isBlank(items)){
        			selItems = jsonParser.parse(items).getAsJsonArray();
            		for(int i = 0 ; i < selItems.size() ; i++){
            			com.google.gson.JsonObject selObj = selItems.get(i).getAsJsonObject();
            			String message = selObj.get("status").getAsString();
            			String line = String.valueOf(i+1) +" | " +selObj.get("date").getAsString() + " | "+selObj.get("sensor").getAsString()+" | "+selObj.get("status").getAsString();
            			/* if(StringUtils.containsIgnoreCase(message, searchKeys)){
           				     line = "<span style='background-color: red'>"+line+"</span>";
           				} */
            			line = line+"<br>";
            			htmlContent+=line;
            			
            		}
            		htmlContent+="<b>Total Event Count :" + totalSelCount+"</b>";
        		}
        		
        	%>
        	   <tr>
        	   <td id="nodownload2"><%=entity.getName()%></td>
        	   <td><%=entity.get(StateConstants.SKU) %></td>
        	   <td><%=entity.get(StateConstants.BMC_VERSION) %></td>
        	   <td><%=entity.get(StateConstants.BIOSVERSION) %></td>
        	   <td><%=ticket%></td>
        	   <td><%=entity.get(StateConstants.SERIAL) %></td>
        	   <td><%=entity.get(StateConstants.RACKID) %></td>
        	   <td><%=entity.get(StateConstants.MANUFACTURER) %></td>
        	   <td><%=entity.get(StateConstants.RESERVED_RESOURCE) %></td>
        	   <td><%=entity.get(StateConstants.ACCOUNT_LABEL) %></td>
        	   <td><%=entity.get(StateConstants.REGION) %></td>
        	   
        	   </tr>
        	    <%if(null != selItems) {%>
        	       <tr>
        	       <td colspan="1">
        	       <td colspan="10">
        	       <table class="table table-condensed table-striped table-layout:fixed">
        	          <thead>
        	          <tr><td style="display:none" id="nodownload3">Asset</td><td style="display:none">SerialNumber</td><td style="display:none">SKU</td><td style="display:none">Rack</td><td><b>No.</b></td><td><b>EventTime</b></td><td><b>Component</b></td><td><b>ErrMsg</b></td></tr>
        	          </thead>
        	          <tbody>
        	          
        	          <% for(int i = 0 ; i < selItems.size() ;i ++){
        	        	  com.google.gson.JsonObject selObj = selItems.get(i).getAsJsonObject();
        	        	  %>
        	            <tr><td style="display:none"><%=entity.getName()%></td><td style="display:none"><%=entity.get(StateConstants.SERIAL)%></td><td style="display:none"><%=entity.get(StateConstants.SKU)%></td><td style="display:none"><%=entity.get(StateConstants.RACKID)%></td><td><%=i%></td><td><%=selObj.get("date").getAsString() %></td><td><%=selObj.get("sensor").getAsString()%></td><td><%=selObj.get("status").getAsString()%></td></tr>
        	          <%} %>
        	          </tbody>
        	          <tr><td id="nodownload4">Total Event Count: <%=totalSelCount%></td></tr>
        	       </table>
        	       
        	       </td>
        	       <td colspan="1">
        	       </tr>
        	   <%} %>
        	<%}%>
     </table>
     <script>
     function exportTableToCSV($table, filename) {
         var $rows = $table.find('tr:has(td),tr:has(th)');

             // Temporary delimiter characters unlikely to be typed by keyboard
             // This is to avoid accidentally splitting the actual contents
             tmpColDelim = String.fromCharCode(11); // vertical tab character
             tmpRowDelim = String.fromCharCode(0); // null character

             // actual delimiter characters for CSV format
             colDelim = '","';
             rowDelim = '"\r\n"';

             // Grab text from table into CSV formatted string
             csv = '"' + $rows.map(
            		 function (i, row) {
		                 var $row = $(row), $cols = $row.find('td,th');
						 //alert($row.html());
						 //var match = /</.exec($row.text());
						 
						 if ($row.html().includes('</table>')) {
						   return '';
						 }
						 if ($row.html().includes('nodownload')) {
							   return '';
						 }
		                 return $cols.map(function (j, col) {
		                     var $col = $(col), text = $col.text();
							 //alert(text);
		                     return text.replace(/"/g, '""'); // escape double quotes
		
		                 }).get().join(tmpColDelim);

             		}
            ).get().join(tmpRowDelim).split(tmpRowDelim).join(rowDelim).split(tmpColDelim).join(colDelim) + '"';



             // Data URI
             csvData = 'data:application/csv;charset=utf-8,' + encodeURIComponent(csv);

             console.log(csv);

             if (window.navigator.msSaveBlob) { // IE 10+
                 //alert('IE' + csv);
                 window.navigator.msSaveOrOpenBlob(new Blob([csv], {type: "text/plain;charset=utf-8;"}), "csvname.csv")
             } 
             else {
                 $(this).attr({ 'download': filename, 'href': csvData, 'target': '_blank' }); 
             }
     }
	$("#export2").on('click', function (event) {
	    exportTableToCSV.apply(this, [$('#sTable'), 'export.csv']);
	});
	</script>
</div>
</div>
	
	
<%}%>
<%} %>

