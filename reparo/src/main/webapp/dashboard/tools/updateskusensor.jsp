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
        <form method="post" action="/reparo/tools/updateskusensor" onsubmit="return validateForm()" name="myform">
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
	            <i class="icon-barcode"></i> Update SKU Sensor - <%=skuconfig.getName()%>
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
		 	<input name="skuconfiguration" value="<%=StringUtils.defaultString(result.getSingle().getName()) %>" type="hidden" />
		 		
				<% List<Entity> componEntities = skuconfig.getChildren("ComponentConfigurations");
				if(null != componEntities && componEntities.size()!=0){
				for(Entity cp : componEntities){
					List<Entity> cpDetails = cp.getChildren("configurationDetails");
				%>
				<tr class="cp">
					<td colspan="8" style="border: 1px solid;border-color: #f5f5f5;border-radius: 5px;">
					<table class="table">
					  <tr>
					     <th class="accordionfont" width="17%">Sensor Types</th>
					     <td width="60%"> <input type="text" name="componentName" style="position:relative;top:1px;height:12px;width:200px;border:1px solid #ccc;margin-left: 0px;" value="<%=cp.get("component") %>"/></td>
					     <td colspan="5"><input type="hidden" value=<%=cp.getName() %> name="componentResourceId" />
					     <div style="float: right;">
					     	<button class="remove btn btn-danger btn-mini" type="button" onclick="deleteComponent(this)">del</button>
					     </div>
					     </td>
					  </tr>					  					    					  
					  <tr>
					    <th>Sensor Names</th>
					    <td colspan="5"></td>
					    <td style="text-align: right">
					     <button class="btn btn-info btn-mini" type="button" onclick="addDetail(this)">addOption</button>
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
 	document.forms[0].action="/reparo/tools/skusensoreditor";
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
	var skuConfiguration = $("#sconfigtable input[name=skuconfiguration]").val();
	element += "\""+skuConfiguration+"\",";
	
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
			if(!op){
				op = "";
			}			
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
