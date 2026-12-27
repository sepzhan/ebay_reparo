<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="java.net.URLDecoder"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="tools" />
</jsp:include>
<form name="switchform" id="switchform" type="POST" action="/reparo/network/configure/"+$('#rack').val() onsubmit="return postpayload();">
<div class="resultdata">
	<div class="span11 box" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-barcode"></i> Configure Switch
		</div>
		<div class="box-table">
			<div class="content-inner">
				Switch configuration utility can be used to configure Top Of the
				Rack Switches. It does the following:
				<ul>
					<li>Add switch to Netranger</li>
					<li>Add/update Inventory</li>
					<li>Restart Pollers</li>
					<li>Configure Cyclades</li>
					<li>Validate switch configuration</li>
				</ul>
				Optionally a trace ticket can be provided. Depending on the success
				of switch configuration, the utility will close or re-assign the
				trace ticket. <br />Currently only <b>Routed L3 TORs</b> can only be configured this way. <br /> <br />
					<table border=0 cellpadding=5 cellspacing=2 id="configureSwitch">
						<tr valign=top>
						<td class="text-center"><b>Switch</b></td><td class="text-center"><b>Distribution Switch</b></td><td class="text-center"><b>Console Server</b></td><td class="text-center"><b>Console Port</b></td>
						<tr valign=top class="switchRow">
							<td><input type="text" required name="switchname" class="input-xxlarge" 
								placeholder="lvs5-ra2049"
								style="position: relative; top: 0px; width: 120px; border: 1px solid #ccc"/></td>
							<td><input type="text" required name="dswitch" class="input-xxlarge"
								placeholder="lvs2-ed05"
								style="position: relative; top: 0px; width: 120px; border: 1px solid #ccc" /></td>
							<td><input type="text" required name="cserver" class="input-xxlarge"
								placeholder="lvs1-ts10"
								style="position: relative; top: 0px; width: 120px; border: 1px solid #ccc" /></td>
							<td><input type="text" required name="cport" class="input-xxlarge"
								placeholder="41"
								style="position: relative; top: 0px; width: 120px; border: 1px solid #ccc" /></td>
							<td><i class="icon-plus" onClick="return insRow();"></i></td>
						</tr>
					</table>
					<table>
						<tr>
							<td><b>Rack</b></td>
						</tr>
						<tr>
							<td><input type="text" name="rack" id="rack"
								class="input-xxlarge" placeholder="SLC:SLC01:02-003:14:22"
								style="position: relative; top: 5px;  width: 200px; border: 1px solid #ccc" /></td>
						</tr>
						<tr>
							<td><b>Trace Ticket (optional)</b></td>
						</tr>
						<tr>
							<td><input type="text" name="traceTicket" id="traceTicket"
								class="input-xxlarge" placeholder="NETWK99999999"
								style="position: relative; top: 5px;  width: 200px; border: 1px solid #ccc" /></td>
						</tr>
						
					</table>
					<input class="btn btn-primary"
						style="position: relative; top: 10px; width: 180px" type="submit"
						value="Configure Switch(es)">
					<br />
				
				
				<div class="modal fade" id="alert" tabindex="-1" role="dialog"
					aria-labelledby="alert" aria-hidden="true">
					<div class="modal-dialog">
						<div class="modal-content">
							<div class="modal-header">
								<button type="button" class="close" data-dismiss="modal"
									aria-hidden="true">&times;</button>
								<h4 class="modal-title" id="myModalLabel">Easy There</h4>
							</div>
							<div class="modal-body">Not more than 6 Switches at a time please!</div>
							<div class="modal-footer">
								<button type="button" class="btn btn-default"
									data-dismiss="modal">Close</button>
							</div>
						</div>
					</div>
				</div>
			</div>
		</div>
	</div>

</div>
	<input type="hidden" name="payload" value="default"/>
	<input type="hidden" name="output" value="html"/>
</form>
<script type="text/javascript">
	function deleteRow(row) {
		var i = row.parentNode.parentNode.rowIndex;
		document.getElementById('configureSwitch').deleteRow(i);
	}

	function insRow() {
		var x = document.getElementById('configureSwitch');
		var new_row = x.rows[1].cloneNode(true);
		var len = x.rows.length;
		if (len == 7) {
			$('#alert').modal('show')
			return

		}
		var index = len + 1;
		var new_cell = new_row.insertCell(5);
		new_cell.innerHTML = "<i class=icon-minus onClick=deleteRow(this);></i>";
		x.appendChild(new_row);

	}

	function createPayload() {
		var table = document.getElementById('configureSwitch');
		var rowLength = table.rows.length;
		var payload = "{\"redirect\": \"true\",";
		 payload += "\"switchInfo\": [";
		$('#configureSwitch tr').each(function(){
			if (payload.indexOf("switchName") > 0) {
		    	console.log("added terminating brace")
	    		payload+=",";
		    }			
			$(this).find("input[name='switchname']").each(function() {
				payload +="{\"switchType\":\"Routed ToRS L3 Switch\",";
				payload += "\"switchName\":"+"\""+this.value+"\",";
		    });
			$(this).find("input[name='dswitch']").each(function() {
				payload += "\"uplinkMap\":[{\"distributionSwitch\":"+"\""+this.value+"\"}],";
		    });
			$(this).find("input[name='cserver']").each(function() {
				payload += "\"consoleSwitch\":"+"\""+this.value+"\",";
		    });
			$(this).find("input[name='cport']").each(function() {
				payload += "\"consolePort\":"+"\""+this.value+"\"}";
		    });
		    
		    
		});
		payload+="]";
		console.log(payload);
		
		var traceTicket = $("#traceTicket").val();
		if (traceTicket != '') {
			payload += ", \"traceTicketId\":" +"\""+traceTicket+"\"}";
		} else {
			payload+= "}";
		}
		console.log(payload);
		$('input[name=payload]').val(payload);
		return payload;
	}
	
	function postpayload() {
		var rack = $('#rack').val();
		createPayload();
		document.forms["switchform"].method = "POST";
		document.forms["switchform"].action = "/reparo/network/configure/"+rack;
		document.forms["switchform"].submit();
	}
</script>
<%@include file="../../apifooter.jsp"%>
