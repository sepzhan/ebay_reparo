<%@page import="java.net.URLEncoder" %>
<%@page import="java.util.Map" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="viewpods" />
</jsp:include>
<div class="resultdata">
<%
EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null) ? null : it.getResult());
%>

<span style="float:right">
<a href="/dashboard/maf/index.jsp">MAF</a><br/>
</span>

<%
if (result == null) {
%>
    <b>Did not find any pods.</b>
<% } else { %>
    <%
    Entity metaData = result.getMetadata();
    Entity fresult = result.getSingle();
    if (fresult.hasChildren()) {
    	 List<Entity> allPods = fresult.getChildren("podsResult");   	 
    	 if (allPods.size() > 0) { 
    	 	String source = metaData.get("source"); 
			String target = metaData.get("target"); %>  
			
			<table border=0 cellpadding=2 cellspacing=2>  
				<tr valign=top><td><b>Target Type &nbsp;&nbsp;</b></td>
        			<td> <%=source%> <br /><br /></td></tr>
        		<tr valign=top><td><b>Target &nbsp;&nbsp;</b></td>
        			<td> <%=target%> <br /><br /></td></tr>
			</table>
			<br />       			
			
	 		<table class="table table-condensed table-nonfluid"><tbody><tr>
	 			<td style="text-align:center"><b>Total Pods</b><br/><div class="btn btn-success btn-small"><h4><%=allPods.size()%></h4></div></td>
	 		</tr></tbody></table>
	 		<br/>
	 		
	 		<table id="table1" class="tablesorter table table-bordered table-striped table-condensed">
		    <thead>
		    <tr><th>Asset</th><th>Fqdn</th><th>Pod IP</th><th>Pod Fqdn</th><th>Cluster</th><th>Namespace</th><th>Application</th>
		    </thead><tbody>
		    <% for (Entity epod : allPods) { %>
		    	<tr>
					<td><%=epod.get("asset")%></td>
					<td><%=epod.get("fqdn")%></td>
					<td><%=epod.get("podip")%></td>
					<td><%=epod.get("podfqdn")%></td>
					<td><%=epod.get("cluster")%></td>
					<td><%=epod.get("namespace")%></td>
					<td><%=epod.get("app")%></td>
				</tr>
		    <% } %>
	 	 </tbody></table>
		<br/><br/><a href="#" id="export2" style="text-decoration:none;color:#000;background-color:#ddd;border:1px solid #ccc;padding:2px;">Download</a>
	 	 	
	 <% } else {%>
	 		<b>Did not find any pods.</b>
	 <% } 
    } else {
    	String msg = it.getStatus().getMessage(); %>
			<h4><%=msg%></h4>
    <% } %>
    
    <script type="text/javascript">
		$("#table1").tablesorter({sortList: [[0,0]]});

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
							if (text.includes('only[[')) {
								text = text.substring(text.indexOf('only[[')+6, text.indexOf(']]'));
								//alert(text);
							}
							//alert(text);
							return text.replace(/"/g, '""'); // escape double quotes

						}).get().join(tmpColDelim);

					}
			).get().join(tmpRowDelim).split(tmpRowDelim).join(rowDelim).split(tmpColDelim).join(colDelim) + '"';



			// Data URI
			csvData = 'data:application/csv;charset=utf-8,' + encodeURIComponent(csv);

			if (window.navigator.msSaveBlob) { // IE 10+
				//alert('IE' + csv);
				window.navigator.msSaveOrOpenBlob(new Blob([csv], {type: "text/plain;charset=utf-8;"}), "csvname.csv")
			}
			else {
				$(this).attr({ 'download': filename, 'href': csvData, 'target': '_blank' });
			}
		}
		$("#export2").on('click', function (event) {
			exportTableToCSV.apply(this, [$('#table1'), 'Total Pods.csv']);
		});
	</script>

<% } %>
</div>

<%@include file="../../apifooter.jsp"%>
