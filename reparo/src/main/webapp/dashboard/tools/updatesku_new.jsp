<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="java.util.ArrayList" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="java.util.List" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="tools" />
</jsp:include>
<style>
	.accordionfont{
		font-size:1em;
		font-family:Arial
		float:right;
	}
	.displayimage {
		float:right;
	}
</style>
<div class="resultdata">
    <div class="span11 box" style="margin:4px;">
        <form method="post" action="/reparo/tools/updatesku" onsubmit="return validateForm()" name="myform">
        <%
		EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
		EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());
		int size = 0;
		if (result == null) {
		%>
		No SKU information available
		<% } else { 
		 for(Entity res : result.getResult()) {
			 Entity skuconfig = result.getSingle();
			 String action = skuconfig.get("action");
			 if(action.equalsIgnoreCase("update")) { %>
			 <div class="box-header" style="background:#EFEFEF">
	            <i class="icon-barcode"></i> Update Sku - <%=skuconfig.getName()%>
	        </div>
	        
	        <%} else {%>
	        <div class="box-header" style="background:#EFEFEF">
	            <i class="icon-barcode"></i> Clone Sku - <%=skuconfig.getName()%>
	        </div>
	       <!--  <div class="box-table">
	        <div class="content-inner"> -->
	        <%} %>
	        <div class="box-table"><div class="content-inner">
		 	<table id="sconfigtable" class="table table-striped table-condensed table-layout:fixed" cellpadding="0">
		 	     <% if(skuconfig.hasSingleChild("serverhwmodel")) {
						Entity serverhwmodel = skuconfig.getSingleChild("serverhwmodel");
						List<Entity> skulist = skuconfig.getChildren("skulist");
						List<Entity> serversku = new ArrayList<Entity>();
						if(skuconfig.getChildren("serversku") != null){
							serversku = skuconfig.getChildren("serversku");
						}
						if(action.equalsIgnoreCase("update")) { %>
						<tr class="info">
							<td class="accordionfont"><b>ServerHWModel</b></td> 
							<td>:</td>
							<td colspan="5" class="accordionfont"><input name="serverhwmodel" value="<%=StringUtils.defaultString(serverhwmodel.getName()) %>" type="hidden" /><%=StringUtils.defaultString(serverhwmodel.getName()) %></td>
						</tr>
						<%}else{ %>
						<tr class="info">
						<td class="accordionfont"><b>ServerHWModel</b></td> 
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="serverhwmodel" required style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.getName()) %>"/></td>
						
						</tr>
						<%} %>
						<tr>
							<th width="20%" class="accordionfont">LogicalDiskCount</th>
							<td width="3%">:</td>
							<td width="30%" class="accordionfont"><input type="text" name="logicaldiskCount" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("logicaldiskCount")) %>"/></td>
						
							<td width="4%" class="accordionfont"></td>
							<th width="15%" class="accordionfont" align="right">Manufacturer</th>
							<td width="3%">:</td>
							<td class="accordionfont"><input type="text" name="manufacturer" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("manufacturer")) %>"/></td>
						</tr>
						<tr>
							<th class="accordionfont">MetaDiskCount</th>
							<td>:</td>
							<td class="accordionfont"><input type="text" name="metadiskcount" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("metadiskcount")) %>"/></td>
						
							<td class="accordionfont"></td>
							<th class="accordionfont">RaidCtrlCount</th>
							<td>:</td>
						 	<td class="accordionfont"><input type="text" name="raidctrlcount" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("raidctrlcount")) %>"/></td>
						
						</tr>
						<tr>
							<th class="accordionfont">ProductName</th>
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="productname" style="position:relative;top:5px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("productname")) %>"/></td>
						</tr>
						<tr>
							<th class="accordionfont">Processors</th>
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="processors" style="position:relative;top:5px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("processors")).replace("\"", "&quot;") %>"/></td>
						</tr>
						<tr>
						 	<th class="accordionfont">RaidCtrlDevice</th>
						 	<td>:</td>
						 	<td colspan="5" class="accordionfont"><input type="text" name="raidctrldevice" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("raidctrldevice")).replace("\"", "&quot;") %>"/></td>
						</tr>
						<tr>
							<th class="accordionfont">NICSpeeds</th>
							<td>:</td>
							<td colspan="5" class="accordionfont"><input type="text" name="nicspeeds" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(serverhwmodel.get("nicspeeds")).replace("\"", "&quot;") %>"/></td>
						</tr>
				
						<tr class="info">
						<td class="accordionfont"><b>ServerSku</b></td>
						<td>:</td>
						<td>
							<select class="multiselect" name="ServerSku" id="ServerSku" multiple size="6">
			                    <% 
			                    for(Entity sku : skulist) { 
			                    	String value = "";
			                    	for(Entity srvsku : serversku) {
				                    	if(srvsku.getName().equalsIgnoreCase(sku.getName())) {
				                       	 	value = "selected=\"selected\"";
				                    	}
			                    	}
			                    %>
			                        <option value="<%=sku.getName()%>" <%=value%>><%=sku.getName()%></option>
			                    <% } %>	
			                </select></td>
			                <td><input class="btn btn-primary" style="position:relative;top:1px;width:150px" onclick="addServerSku()" value="Add ServerSku"></td>
			                <td colspan="3"><input class="btn btn-primary" style="position:relative;top:1px;width:150px" onclick="editserversku()" value="Edit ServerSku"></td>
			            </tr>
						<% List<Entity> newlyaddedserverskulist = skuconfig.getChildren("newskulist");
						if(newlyaddedserverskulist != null && newlyaddedserverskulist.size() > 0){%>
							<tr class="serversku">
							<td colspan="7">
								<table id="skutable" class="table table-striped table-condensed">
									<tr>
										<th class="accordionfont">SkuName</th>
										<th class="accordionfont">MemoryTotal</th>
										<th class="accordionfont">PhyProcessorCount</th>
										<th class="accordionfont">PhysicalDisksCount</th>
										<th class="accordionfont">ProcessorCount</th>
										<th class="accordionfont">NICCount</th>
										<th class="accordionfont">Action</th>
									</tr>
									<%for(Entity newsku : newlyaddedserverskulist) { %>
									<tr class="sku">
										<td class="accordionfont"><input type="text" name="skuname" style="position:relative;top:1px;height:12px;width:150px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.getName()) %>"/></td>
										<td class="accordionfont"><input type="text" name="memorytotal" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("memorytotal")) %>"/></td>
										<td class="accordionfont"><input type="text" name="phyprocessorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("phyprocessorcount")) %>"/></td>
										<td class="accordionfont"><input type="text" name="physicaldiskscount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("physicaldiskscount")) %>"/></td>
										<td class="accordionfont"><input type="text" name="processorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("processorcount")) %>"/></td>
										<td class="accordionfont"><input type="text" name="niccount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=StringUtils.defaultString(newsku.get("niccount")) %>"/></td>
										<td>
											<!--  <input class="btn btn-primary" name="add" style="position:relative;top:1px;height:25px;width:25px" type="button" value="+" onclick="clonesku()">-->
											<input class="remove btn btn-danger" name="delete" style="position:relative;top:1px;height:25px;width:25px" type="button" value="-" >
										</td>
									</tr>
									<%} %>
								</table>
							</td>
							</tr>
						<%} else { %>
						<tr class="serversku" style="display: none;">
							<td colspan="7">
								<table id="skutable" class="table table-striped table-condensed">
									<tr>
										<th class="accordionfont">SkuName</th>
										<th class="accordionfont">MemoryTotal</th>
										<th class="accordionfont">PhyProcessorCount</th>
										<th class="accordionfont">PhysicalDisksCount</th>
										<th class="accordionfont">ProcessorCount</th>
										<th class="accordionfont">NICCount</th>
										<th class="accordionfont">Action</th>
									</tr>
									<tr class="sku">
										<td class="accordionfont"><input type="text" name="skuname" style="position:relative;top:1px;height:12px;width:150px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="memorytotal" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="phyprocessorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="physicaldiskscount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="processorcount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td class="accordionfont"><input type="text" name="niccount" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc"/></td>
										<td>
											<!--  <input class="btn btn-primary" name="add" style="position:relative;top:1px;height:25px;width:25px" type="button" value="+" onclick="clonesku()">-->
											<input class="remove btn btn-danger" name="delete" style="position:relative;top:1px;height:25px;width:25px" type="button" value="-" >
										</td>
									</tr>
								</table>
							</td>
						</tr>
						<%} %>
				<% } %>
		 	
		 	
		 		<%if(action.equalsIgnoreCase("update")) { %>
				<tr class="info">
					<td class="accordionfont"><b>Sku Configuration</b></td> 
					<td>:</td>
					<td colspan="6" class="accordionfont"><input name="skuconfiguration" value="<%=StringUtils.defaultString(skuconfig.getName()) %>" type="hidden" /><%=StringUtils.defaultString(skuconfig.getName()) %>
					<div style="float: right;">
					 <button class="btn btn-info btn-mini" onclick="addComponent(this)" type="button">add Component</button>
					</div>
					</td>
					
				</tr>
				<%}else{ %>
				<tr class="info">
					<td class="accordionfont"><b>Sku Configuration</b></td> 
					<td>:</td>
					<td colspan="6" class="accordionfont"><input type="text" name="skuconfiguration"  required style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.getName()) %>"/>
						<div style="float: right;margin-right: 20px;">
						 <button class="btn btn-info btn-mini" onclick="addComponent(this)" type="button">add Component</button>
						</div>
					</td>
				</tr>
				
				<%} %>
				<tr>
				      <td class="accordionfont"><b>SkuOperations</b></td> 
				      <td class="accordionfont" colspan="6"><textarea rows="5" style="width: 100%;resize: none;" class="jsonvalue" name="skuOperations"><%=skuconfig.get("operations") %></textarea></td>
				</tr>
				
				<tr>
					<th class="accordionfont">BiosVersion</th> 
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="biosversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("biosversions")).replace("\"", "&quot;")  %>"/></td>
				
					</tr><tr>
					<th class="accordionfont">BmcVersion</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="bmcversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("bmcversions")).replace("\"", "&quot;")  %>"/></td>
				</tr>
				<tr>
					<th class="accordionfont">RaidCtrlRaidLevel</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" name="raidctrlraidlevels" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("raidctrlraidlevels")) %>"/></td>
				
					</tr><tr>
					<th class="accordionfont">RaidCtrlVersion</th>
					<td>:</td>
				 	<td colspan="5" class="accordionfont"><input type="text" name="raidctrlversions" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("raidctrlversions")).replace("\"", "&quot;")  %>"/></td>
				</tr>
				<% List<Entity> componEntities = skuconfig.getChildren("ComponentConfigurations");
				if(null != componEntities && componEntities.size()!=0){
				for(Entity cp : componEntities){
					List<Entity> cpDetails = cp.getChildren("configurationDetails");
				%>
				<tr class="cp">
					<td colspan="8" style="border: 1px solid;border-color: #f5f5f5;border-radius: 5px;">
					<table class="table">
					  <tr>
					     <th class="accordionfont" width="17%">Component</th>
					     <td width="60%"> <input type="text" name="componentName" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc;margin-left: 0px;" value="<%=cp.get("component") %>"/></td>
					     <td colspan="5"><input type="hidden" value=<%=cp.getName() %> name="componentResourceId" />
					     <div style="float: right;">
					     	<button class="remove btn btn-danger btn-mini" type="button" onclick="deleteComponent(this)">del</button>
					     </div>
					     </td>
					  </tr>
					  <tr>
					      <th>operations</th>
					      <td colspan="6"> 
					      <textarea rows="5" style="width: 100%;resize: none;" class="jsonvalue" name="componentOperations"><%=cp.get("operations") %></textarea>
					      </td>
					   </tr>
					    
					  
					  <tr>
					    <th>ConfigurationDetails</th>
					    <td colspan="5"></td>
					    <td style="text-align: right">
					     <button class="btn btn-info btn-mini" type="button" onclick="addDetail(this)">addDetail</button>
					    </td>
					  </tr>
					  
					  <%
					    if(null != cpDetails && cpDetails.size()!=0){
						for (Entity item : cpDetails) {
					  %>
						<tr class="configDetail">
							<td><input type="text" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="<%=item.getName() %>" name="itemName"/></td>
							<td colspan="5"><textarea style="width: 750px;resize: none;" class="jsonvalue" rows="8" name="itemValue"><%=item.get("value")%></textarea></td>
							<td style="text-align: right;">
								<button type="button" class="remove btn btn-danger btn-mini" value="&times;"  onclick="deleteDetail(this)">&times;</button>
							</td>
						</tr>
						<%
							}}else {
						%>
						<tr style="display: none" class="configDetail">
							<td><input type="text" style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="" name="itemName"/></td>
							<td colspan="5"><textarea style="width: 750px;resize: none;" class="jsonvalue" rows="8" name="itemValue"></textarea></td>
							<td style="text-align: right;">
							    <button type="button" class="remove btn btn-danger btn-mini" value="&times;"  onclick="deleteDetail(this)">&times;</button>
							</td>
						</tr>
						
					<%} %>
					</table>
					</td>
				</tr>
				<%} 
				} else { %>
				<tr class="cp" style="display: none">
					<td colspan="8">
				      <table class="table">
					  <tr>
					     <th class="accordionfont" width="17%">Component</th>
					     <td width="60%"> <input type="text" name="componentName" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc;margin-left: 0px;" value=""/></td>
					     <td colspan="5"><input type="hidden" name="componentResourceId" />
					     <div style="float: right;">
					     	<button class="remove btn btn-danger btn-mini" type="button" onclick="deleteComponent(this)">del</button>
					     </div>
					     </td>
					  </tr>
					  <tr>
					      <th>operations</th>
					      <td colspan="6"> 
					      <textarea rows="5" style="width: 100%;resize: none;" class="jsonvalue" name="componentOperations"></textarea>
					      </td>
					   </tr>
					    
					  
					  <tr>
					    <th>ConfigurationDetails</th>
					    <td colspan="5"></td>
					    <td style="text-align: right">
					     <button class="btn btn-info btn-mini" type="button" onclick="addDetail(this)">addDetail</button>
					    </td>
					  </tr>
					  <tr class="configDetail" style="display: none">
							<td><input type="text"  style="position:relative;top:1px;height:12px;width:100px;border:1px solid #ccc" value="" name="itemName" /></td>
							<td colspan="5"><textarea style="width: 750px;resize: none;" class="jsonvalue" rows="8" name="itemValue"></textarea></td>
							<td style="text-align: right;">
							    <button type="button" class="remove btn btn-danger btn-mini" value="&times;"  onclick="deleteDetail(this)">&times;</button>
							</td>
					  </tr>
					
					</table>
					</td>
				</tr>
				
				<%} %>
				
				
				<tr>
					<th class="accordionfont">Comments</th>
					<td>:</td>
					<td colspan="5" class="accordionfont"><input type="text" required name="comments" style="position:relative;top:1px;height:12px;width:400px;border:1px solid #ccc" value="<%=StringUtils.defaultString(skuconfig.get("comments")) %>"/></td>
				</tr>
				<tr>
				<td>
				 <% if(action.equalsIgnoreCase("update")) { %>
					 <input class="btn btn-primary" name="skuaction" style="position:relative;top:1px;width:150px" type="submit" value="Update">
		        <%} else {%>
		        	 <input class="btn btn-primary" name="skuaction" style="position:relative;top:1px;width:150px" type="submit" value="Create">
		        <%} %>
				</td>
				<td></td>
				<td>
				<input class="btn btn-primary" style="position:relative;top:1px;width:150px" onclick="skulistview()" value="Cancel">
				</td>
				<td colspan = "4"></td>
				</tr>
			</table>

		 <%}} %>
        <input type=hidden name="serverskujson" value="default"/>
        <input type="hidden" name="skuConfigruationjson" value="">
        <input type=hidden name="message" id="message" value="Success"/>	
        </form>
        </div>
        
    </div>
</div>

<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">

$(function(){
	$(".jsonvalue").each(function() {
		$(this).html(syntaxJson($(this).text()));
	});
	
});
function skulistview(){
	$('body').addClass('loading');
	document.forms[0].method="GET";
 	document.forms[0].action="/reparo/tools/skueditor";
 	document.forms[0].submit();
}

function editserversku() {
	$('body').addClass('loading');
	document.forms[0].method="GET";
 	document.forms[0].action="/reparo/tools/serversku";
 	document.forms[0].submit();
}

function updatesku(){
	var beginStr = "{\"serversku\" :[";
	var endStr = "]}";
	var element="";
	$('#skutable td').find("input").each(function() {
		 if(this.name == "skuname") {
			 element = element + "{";
			 element = element + "\"" + this.name + "\":" + "\"" + this.value + "\", ";
		 } else if(this.name == "niccount") {
			element = element + "\"" + this.name + "\":" + "\"" + this.value + "\" "; 
			element = element + "},";
		 } else if(this.name == "add" || this.name == "delete") {
			 element = element;
		 } else {
			element = element + "\"" + this.name + "\":" + "\"" + this.value + "\", ";
	 	}
	});
	//remove last character ie ','
	element = element.replace(/.$/g, '');
    var jsonobj = beginStr+element+endStr;
    
    $('input[name=serverskujson]').val(jsonobj);
}

function addServerSku() {
	var isVisible = ($(".serversku").is(":visible"));
	if(isVisible) {
		clonesku();
	} else {
		$(".serversku").show();
	}
}

function clonesku() {
	var $tr    = $('.sku:last');
    var $clone = $tr.clone();
    $clone.find(':text').val('');
    $tr.after($clone);
}

$('#skutable').on('click', '.remove', function () {
	if($('#skutable tr').length == 2) {
		//blanks first row elements as we are not deleting, we are just hiding
		$('#skutable td').find("input").each(function() {
			if(this.name != "delete") {
				this.value = "";
			}
		});
		$(".serversku").hide();
	} else {
    	$(this).closest('tr').remove();
	}
});

function validateForm(){
	$('body').addClass('loading');
	updatesku();
	retrieveSkuConfiguration();
	return validate();
}

function validate() {
    var msg = '';
	$('#sconfigtable tr').find("input").each(function() {
		if((this.name == "biosversions")|| (this.name == "bmcversions") || (this.name == "raidctrlversions") || (this.name == "nicspeeds")) {
			if(this.value.length > 0) {
				if(!IsJson(this.value)) {
					msg = msg + this.name + " is not a valid json object, ";
				}
			}
		}	
	});
	var cp = $("#sconfigtable tr[class=cp]");
	if(cp.length == 1 && !cp.is(":visible")){
		
	}else{
		$("#sconfigtable tr[class=cp]").each(function(){
			var details = $(this).find("table tr[class=configDetail]");
			if(details.length == 1 && !details.is(":visible")){
				
			}else{
				details.each(function(){
					var itemName = $(this).find("input[name=itemName]").val();
					var itemValue = $(this).find("textarea[name=itemValue]").val();
					if(itemName == ''){
						msg += 'itemName can not be empty;';
						$(this).find("input[name=itemName]").css("border-color","red");
					}else if(itemValue == ''){
						msg += 'itemValue can not be empty;';
						$(this).find("textarea[name=itemValue]").css("border-color","red");
					}else{
						if(!IsJson(itemValue)) {
							msg = msg + itemName + " is not a valid json object, ";
						}
					}
					if(msg.length > 0){
						return false;
					}else{
						$(this).find("input[name=itemName]").css("border-color","#f5f5f5");
						$(this).find("textarea[name=itemValue]").css("border-color","#f5f5f5");
					}
					
				});
			}
			
		});
	}
	$("textarea[class=jsonvalue]").each(function(){
		if($(this).is(":visible") && $(this).val() != ''){
			if(!IsJson($(this).val())){
				msg+= "not a valid json object";
				$(this).css("border-color","red");
				return false;
			}else{
				$(this).css("border-color","#f5f5f5");
			}
		}
	});
	
	if(msg.length > 0) {
		$('body').removeClass('loading');
		handleError(msg);
		 $("html, body").scrollTop(0);
		 alert(msg);
		return false;
	}
	return true;
}

function IsJson(str) {
    try {
        JSON.parse(str);
    } catch (e) {
        return false;
    }
    return true;
}

function syntaxJson(data) {
	try {
		var json = data;
		if (typeof json != 'object') {
			json = JSON.parse(data);
		}
		if (typeof json == 'object') {
			json = JSON.stringify(json, undefined, 2);
			if(json == 'null' || json == '{}'){
				json = '';
			}
			return  json;
		}
		
		
	} catch (e) {
	}
	return  data ;
}

function deleteComponent(obj){
	
	var cpSize = $("tr[class=cp]").length;
	if(cpSize > 1){
		$(obj).closest("tr[class=cp]").remove();
	}else{
		$("tr[class=cp]").css("display","none");
		$("tr[class=cp]").find("input[name=componentResourceId]").val("");
	}
}

function addComponent(obj){
	var cpSize = $("tr[class=cp]").length;
	if(cpSize == 1){
		var visiable = $("tr[class=cp]").is(":visible");
		if(visiable){
			var clone = $("tr[class=cp]").clone();
			$(clone).find("input").each(function(){
				$(this).val("");
			});
			$(clone).find("textarea[class=jsonvalue]").each(function(){
				$(this).val("");
			});
			$("tr[class=cp]").after($(clone));
		}else{
			$("tr[class=cp]").find("input").each(function(){
				$(this).val("");
			});
			$("tr[class=cp]").find("textarea[class=jsonvalue]").each(function(){
				$(this).val("");
			});
			$("tr[class=cp]").show();
		}
	}else{
		var lastCp =  $("tr[class=cp]:last");
		var clone = $(lastCp).clone();
		$(clone).find("input").each(function(){
			$(this).val("");
		});
		$(clone).find("textarea[class=jsonvalue]").each(function(){
			$(this).val("");
		});
		$(lastCp).after($(clone));
	}
	
	var details = $("tr[class=cp]:last").find("table").find("tr[class=configDetail]").length;
	if(details > 1){
		var index = 0;
		
		$("tr[class=cp]:last").find("table").find("tr[class=configDetail]").each(function(id,value){
			
			if(index == 0){
			}else{
				$(value).remove();
			}
			++index;
			
			
		});
		
		$("tr[class=cp]:last").find("table").find("tr[class=configDetail]").css("display","none");
	}else{
		var details = $("tr[class=cp]:last").find("table").find("tr[class=configDetail]");
		var visible = $(details).is(":visible");
		if(visible){
			$(details).css("display","none");
		}
	}
	$("tr[class=cp]:last").find("input[name=componentResourceId]").val("");
	$("tr[class=cp]:last").find("input[type=text]:first").focus();
}

function addDetail(obj){
	var details = $(obj).closest("table").find("tr[class=configDetail]");
	var detail_length = details.length;
	if(detail_length == 1){
		var visible = $(details).is(":visible");
		if(visible){
			var clone = $(details).clone();
			$(clone).find("input[type=text]").each(function(){
				$(this).val("");
			});
			$(clone).find("textarea[name=itemValue]").each(function(){
				$(this).val("");
				
			});
			$(details).after($(clone));
		}else{
			$(details).find("input[type=text]").each(function(){
				$(this).val("");
			});
			$(details).find("textarea[name=itemValue]").each(function(){
				$(this).val("");
				
			});
			$(details).show();
		}
	}else{
		var lastDetail = $(obj).closest("table").find("tr[class=configDetail]:last");
		var clone = $(lastDetail).clone();
		$(clone).find("input[name=itemName]").each(function(){
			$(this).val("");
		});
		$(clone).find("textarea[name=itemValue]").each(function(){
			$(this).val("");
		});
		$(lastDetail).after($(clone));
	}
	
	$(obj).closest("table").find("tr[class=configDetail]:last").find("input[type=text]:first").focus();
	
}

function deleteDetail(obj){
	var details = $(obj).closest("table").find("tr[class=configDetail]").length;
	if(details == 1){
		$(obj).closest("tr[class=configDetail]").css("display","none");
	}else{
		$(obj).closest("tr[class=configDetail]").remove();
	}
	
}
function retrieveSkuConfiguration(){
	var len = $("#sconfigtable tr[class=cp]").length;
	var beginStr = "{\"skuConfiguration\" :";
	var endStr = "}";
	var element = "";
	var jsonobj = "";
	var skuConfiguration = $("#sconfigtable tr td input[name=skuconfiguration]").val();
	element += "\""+skuConfiguration+"\",";
	var skuOperations = $("#sconfigtable tr td textarea[name=skuOperations]").val();
	if(skuOperations == '' || null == skuOperations || "null" == skuOperations){
		skuOperations = "{}";
	}
	element +="\"operations\":"+ skuOperations+",";
	if(len == 1 && !$("#sconfigtable tr[class=cp]").is(":visible")){
		element+="\"ComponentConfigurations\":[]";
		jsonobj = beginStr+element+endStr;
		
	}else{
		element+="\""+"ComponentConfigurations"+"\":[";
		$("#sconfigtable tr[class=cp]").each(function(){
			var componentName = $(this).find("input[name=componentName]").val();
			var componentResourceId = $(this).find("input[name=componentResourceId]").val();
			
			element+="{\"component\":\""+componentName+"\",\"resourceId\":\""+componentResourceId+"\",\"configurationDetails\":{";
			var details = $(this).find("table tr[class=configDetail]");
			if(details.length == 1 && !details.is(":visible")){
				element+="},";
			}else{
				details.each(function(){
					var itemName = $(this).find("input[name=itemName]").val();
					var itemValue = $(this).find("textarea[name=itemValue]").val();
					element+="\""+itemName+"\":"+itemValue+",";
				})
				element = element.substring(0, element.lastIndexOf(","))+"},";
			}
			var op = $(this).find("textarea[name=componentOperations]").val();
			if(op == ""){
				element = element.substring(0, element.lastIndexOf(","));
				element+= "},";
			}else{
				element+="\"operations\":"+op+"},";
			}
			
			
		});
		element = element.substring(0, element.lastIndexOf(","))+"]";
		jsonobj = beginStr+element+endStr;
	}
	console.log(jsonobj);
	
	$("input[name=skuConfigruationjson]").val(jsonobj);
}

</script>
