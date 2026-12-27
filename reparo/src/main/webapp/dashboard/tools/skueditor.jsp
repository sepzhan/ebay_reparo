<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@page import="java.util.List"%>
<%@page import="java.util.ArrayList"%>
<%@page import="java.net.URLEncoder"%>
<%@page import="com.ebay.cloud.reparo.auth.AuthManager" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
	<jsp:param name="header" value="tools" />
</jsp:include>
<style>
pre {
	padding: 5px;
	margin: 5px;
}

.string {
	color: green;
}

.number {
	color: darkorange;
}

.boolean {
	color: blue;
}

.null {
	color: magenta;
}

.key {
	color: red;
}

/* .component {
	border: 1px solid;
	border-color: #f5f5f5;
	border-radius: 4px;
	margin-bottom: 20px;
} */

.component-heading {
	margin-bottom: 20px;
	font-weight: bold;
}

.component-body {
	padding: 2px 10px;
}

.component-footer {
	
}

.configDetails {
	margin-top: 20px;
}

.font {
	font-weight: bold;
	font-size: 1.2em;
	font-family: "HelveticaNeue-Light", "Helvetica Neue Light",
		"Helvetica Neue", Helvetica, Arial, "Lucida Grande",
		sans-serif !important;
}

td.itemheader {
	text-align: left;
	
	padding: 3px 4px;
	width: 120px;
	font-weight: bolder;
	text-shadow: "0 -1px 0 rgba(0, 0, 0, 0.25)";
	font-size: 1em;
	font-family: "HelveticaNeue-Light", "Helvetica Neue Light",
		"Helvetica Neue", Helvetica, Arial, "Lucida Grande",
		sans-serif !important;
}
</style>

<div class="resultdata">
	<div class="span11 box" style="margin: 4px">
		<div class="box-header" style="background: #EFEFEF">
			<i class="icon-barcode"></i> SKU Editor <span style="float: right">
			</span>
		</div>
		<div class="box-table">
			<div class="content-inner">
				<form id="myform">
					<%
						EntityResponse it = (EntityResponse) pageContext.findAttribute("it");
						String successMsg = it.getStatus().getMessage();
						EntityResult result = (it == null
								? null
								: (it.getResult() == null || it.getResult().getResult() == null
										|| it.getResult().getTotalNum() == 0) ? null : it.getResult());
						int size = 0;
						if (result == null) {
					%>
					No SKU information available
					<%
						} else {
					%>
					
					<select id="selector-firmwareNames" class="span4 selector" style="position: relative; margin-bottom: 30px;border:1px solid; border-color: #f5f5f5"
						name="firmwareNames" onchange="return showSkuBySelector(this);">
						<%
						    
							for (Entity sc : result.getResult()) {
								
						%>
						<option 
							value="<%=StringUtils.defaultString(sc.getName())%>"><%=StringUtils.defaultString(sc.getName())%></option>
						
						<%} %>
					</select>
					
					    <%
										if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU))
												|| AuthManager.getInstance().isSKUEditor(it.getUser())) {
									%>
									<div style="float: right;">
										<div class="navcog">
											<ul class="nav nav-list">
												<li class="dropdown"><a class="btn dropdown-toggle"
													data-toggle="dropdown" href="#"> <i class="icon-cog"></i><b
														class="caret"></b></a>
													<ul class="dropdown-menu pull-right">
														<li class="line-height: 20px;white-space: nowrap;"><a
															href="javascript:{}" title="Update Sku"
															onclick="operatesku('update')"><i class="icon-edit"></i><small>Edit</small></a>
														</li>
														<li class="line-height: 20px;white-space: nowrap;"><a
															href="javascript:{}" title="Create Sku"
															onclick="operatesku('clone')"><i class="icon-edit"></i><small>Clone</small></a>
														</li>
													</ul></li>
											</ul>
										</div>
									</div> 
									<%
 									}
 									%>


					<%
						for (Entity skuconfig : result.getResult()) {
								List<Entity> componEntities = skuconfig.getChildren("ComponentConfigurations");
					%>
					<div class="skudiv"
						id="div-<%=StringUtils.defaultString(skuconfig.getName())%>"
						style="display: none;">
						<table
							class="table table-condensed table-striped table-layout:fixed">
							<tr class="skuconfiguration">
							</tr>
							<tr class="info skuconfiguration">
								<td class="accordionfont">Sku Configuration</td>
								<td>:</td>
								<td colspan="6" class="accordionfont"><span><%=StringUtils.defaultString(skuconfig.getName())%></span>
 								</td>
							</tr>
					
		                    <tr class="skuconfiguration">
								<th class="accordionfont">BiosVersion</th>
								<td>:</td>
								<td colspan="5" class="accordionfont"><%=StringUtils.defaultString(skuconfig.get("biosversions"))%></td>
							</tr>
							<tr>
								<th class="accordionfont">BmcVersion</th>
								<td>:</td>
								<td colspan="6" class="accordionfont"><%=StringUtils.defaultString(skuconfig.get("bmcversions"))%></td>
							</tr>
							<tr class="skuconfiguration">
								<th class="accordionfont">RaidCtrlRaidLevel</th>
								<td>:</td>
								<td colspan="6" class="accordionfont"><%=StringUtils.defaultString(skuconfig.get("raidctrlraidlevels"))%></td>
							</tr>
							<tr>
								<th class="accordionfont">RaidCtrlVersion</th>
								<td>:</td>
								<td colspan="6" class="accordionfont"><%=StringUtils.defaultString(skuconfig.get("raidctrlversions"))%></td>
							</tr>
							<% if(StringUtils.isNotBlank(skuconfig.get("operations"))) {%>
							<tr class="skuconfiguration">
							    <th class="accordionfont">SkuOperations</th>
								<td>:</td>
								<td colspan="6" class="jsonvalue" ><%=StringUtils.defaultString(skuconfig.get("operations")) %></td>
							
							</tr>
							<%} %>
							<% if(null != componEntities && componEntities.size() > 0){
								for(Entity cp : componEntities){
									List<Entity> cpDetails = cp.getChildren("configurationDetails");
								%>
								
							<tr class="info skuconfiguration">
								<td class="accordionfont">Component</td>
								<td>:</td>
								<td colspan="6"><%=StringUtils.defaultString(cp.get("component"))%></td>
							</tr>
							<% if(StringUtils.isNotBlank(cp.get("operations"))){ %>
							<tr>
							   <th class="accordionfont">Operations</th>
							   <td>:</td>
							   <td colspan="6" class="jsonvalue"><%=StringUtils.defaultString(cp.get("operations"))%></td>
							</tr>
							<%} %>
							<% if(null != cpDetails && cpDetails.size() > 0) {%>
							<tr>
							<th class="accordionfont" colspan="8">configDetails</th>
							</tr>
							<% for(Entity item : cpDetails){ %>
							
							<tr>
							 <td class="accordionfont"><%=item.getName() %></td>
							 <td>:</td>
							 <td colspan="6" class="jsonvalue"><%=item.get("value") %></td>
							</tr>
							
							<%} %>
							<%} %>
							
							<%} }%>
							
						</table>

                        </div>
						<div id="div-serverhwmodel" style="overflow: scroll;display: none">
							<table
								class="table table-condensed table-striped table-layout:fixed">
								<tr class="info serverhwmodel">
									<td class="accordionfont">ServerHWModel</td>
									<td>:</td>
									<td colspan="5" class="accordionfont"><span id="_name"></span></td>
									<td></td>
								</tr>
								<tr class="serverhwmodel">
									<th width="20%" class="accordionfont">LogicalDiskCount</th>
									<td width="3%">:</td>
									<td width="30%" class="accordionfont"><span
										id="logicaldiskCount"></span></td>
									<td width="4%" class="accordionfont"></td>
									<th width="15%" class="accordionfont" align="right">Manufacturer</th>
									<td width="3%">:</td>
									<td width="25%" class="accordionfont"><span
										id="manufacturer"></span></td>
									<td></td>
								</tr>
								<tr class="serverhwmodel">
									<th class="accordionfont">MetaDiskCount</th>
									<td>:</td>
									<td class="accordionfont"><span id="metadiskcount"></span></td>
									<td class="accordionfont"></td>
									<th class="accordionfont">RaidCtrlCount</th>
									<td>:</td>
									<td class="accordionfont"><span id="raidctrlcount"></span></td>
									<td></td>
								</tr>
								<tr class="serverhwmodel">
									<th class="accordionfont">ProductName</th>
									<td>:</td>
									<td colspan="5" class="accordionfont"><span
										id="productname"></span></td>
								</tr>
								<tr class="serverhwmodel">
									<th class="accordionfont">Processors</th>
									<td>:</td>
									<td colspan="5" nowrap class="accordionfont"><span
										id="processors"></span></td>
									<td></td>
								</tr>
								<tr class="serverhwmodel">
									<th class="accordionfont">RaidCtrlDevice</th>
									<td>:</td>
									<td colspan="5" nowrap class="accordionfont"><span
										id="raidctrldevice"></span></td>
									<td></td>
								</tr>
								<tr class="serverhwmodel">
									<th class="accordionfont">NICSpeeds</th>
									<td>:</td>
									<td colspan="5" nowrap class="accordionfont"><span
										id="nicspeeds"></span></td>
									<td></td>
								</tr>

								<tr class="info serversku">
									<td class="accordionfont">ServerSku</td>
									<td>:</td>
									<td colspan="5" class="accordionfont"><span id="_name"></span></td>
									<td></td>
								</tr>
								<tr class="serversku">
									<th class="accordionfont">MemoryTotal</th>
									<td>:</td>
									<td class="accordionfont"><span id="memorytotal"></span></td>
									<td class="accordionfont"></td>
									<th class="accordionfont">NICCount</th>
									<td>:</td>
									<td class="accordionfont"><span id="niccount"></span></td>
									<td></td>
								</tr>
								<tr class="serversku">
									<th class="accordionfont">PhyProcessorCount</th>
									<td>:</td>
									<td class="accordionfont"><span id="phyprocessorcount"></span></td>
									<td class="accordionfont"></td>
									<th class="accordionfont">PhysicalDisksCount</th>
									<td>:</td>
									<td class="accordionfont"><span id="physicaldiskscount"></span></td>
									<td></td>
								</tr>
								<tr class="serversku">
									<th class="accordionfont">ProcessorCount</th>
									<td>:</td>
									<td colspan="5" class="accordionfont"><span
										id="processorcount"></span></td>
									<td></td>
								</tr>

							</table>
						</div>
						
					<%
						}
					%>

					<%
						}
					%>
					<input type="hidden" id="globalmessage" value="<%=successMsg%>" />
				</form>
			</div>
		</div>
	</div>
</div>

<%@include file="../../apifooter.jsp"%>
<script type="text/javascript">
	var skuConfigVerboseInformation = {};

	$(window).on("load",function() {
		var msg = $('#globalmessage').val();
		var lowermsg = '';
		if(null != msg){
			lowermsg = msg.toLowerCase();
		}
		if (lowermsg.indexOf("success") != -1) {
			handleSuccess(msg);
		}else if(lowermsg.indexOf("fail") !=-1|| lowermsg.indexOf("error") != -1|| lowermsg.indexOf("exception") != -1){
			handleError(msg);
		}
	});

	$(document)
			.ready(
					function() {
						// Formatting Json
						$('.jsoncontent')
								.each(
										function() {
											if (IsJson(this.innerHTML)) {
												$(this)
														.html(
																"<pre>"
																		+ JSON
																				.parse(this.innerHTML)
																		+ "</pre>");
											}
										});

						$(".selector").each(function() {
							if (this.name == "firmwareNames") {
								showSkuBySelector(this);
							}
						});

						
						// sku-config-verbose-information
						try {
							$
									.ajax({
										url : '/reparo/tools/skueditor?filter=verbose&output=json',
										processData : false,
										contentType : false,
										type : 'GET',
										dataType : 'JSON',
										cache : false,
										success : function(data) {
											var status = data.status;
											if ("OK" == status.status
													&& data.result.totalNum > 0) {
												$(data.result.result)
														.each(
																function() {
																	skuConfigVerboseInformation[this._name] = this._children;
																});
												console
														.log('Loaded sku verbose information');
											}
										},
										error : function(err) {
											handleError(err.description);
										}
									});
						} catch (err) {
							handleError(err.description);
						}

						$(".jsonvalue").each(function() {
							$(this).html(syntaxJson($(this).text()));
						});
					});

	function showSkuBySelector(sobj) {
		clearFailure();

		$(".skudiv").each(function() {
			$(this).hide();
		});

		var skuconfigid = sobj.options[sobj.selectedIndex].value;
		
		$("#div-" + skuconfigid).show();

		// Clear data
		$('#div-serverhwmodel').find('span').each(function() {
			$(this).html('<i class="icon-refresh"></i>');
		});

		$("#div-serversku").find('span').each(function() {
			$(this).html('<i class="icon-refresh"></i>');
		});

		// Load data
		if ($("#div-" + skuconfigid).find('.serverhwmodel').length == 0
				|| $("#div-" + skuconfigid).find('.serversku').length == 0) {
			var $lastRow = $("#div-" + skuconfigid).find(
					'.skuconfiguration:first');
			if ($("#div-" + skuconfigid).find('.serverhwmodel').length == 0) {
				$('#div-serverhwmodel').find('.serverhwmodel').each(function() {
					var $clone = $(this).clone();
					$lastRow.after($clone);
					$lastRow = $clone;
				});
			} else {
				var $lastRow = $("#div-" + skuconfigid).find(
						'.serverhwmodel:first');
			}
			if ($("#div-" + skuconfigid).find('.serversku').length == 0) {
				$('#div-serverhwmodel').find('.serversku').each(function() {
					var $clone = $(this).clone();
					$lastRow.after($clone);
					$lastRow = $clone;
				});
			}
			loadSkuConfigDetails(skuconfigid);
		} 
	
	}

	function loadSkuConfigDetails(skuconfigid) {
		try {
			if (skuConfigVerboseInformation.hasOwnProperty(skuconfigid)) {
				populatedata(skuConfigVerboseInformation[skuconfigid],
						skuconfigid);
				console.log('Loaded sku from cache');
				return;
			}
		} catch (err) {
			handleError(err.description);
		}
		var msg = '';
		try {
			$
					.ajax({
						url : '/reparo/tools/skueditor/' + skuconfigid
								+ '?output=json',
						processData : false,
						contentType : false,
						type : 'GET',
						dataType : 'JSON',
						cache : false,
						beforeSend : function() {
							// console.log('Loading information of SKU ' + skuconfigid)
						},
						complete : function() {
						},
						success : function(data) {
							var status = data.status;
							if ("OK" == status.status) {
								if (data.result.totalNum > 0) {
									$(data.result.result).each(
											function() {
												populatedata(this._children,
														skuconfigid);
											});
								} else {
									handleFailure("No information found.",
											skuconfigid);
								}
							} else {
								handleFailure(status.message, skuconfigid);
							}
						},
						error : function(err) {
							handleFailure(err.description, skuconfigid);
						}
					});
		} catch (err) {
			handleFailure(err.description, skuconfigid);
		}
	}

	function handleFailure(msg, skuconfigid) {
		handleError(msg);
		$('#div-' + skuconfigid).find('.serverhwmodel').each(function() {
			$(this).remove();
		});
		$('#div-' + skuconfigid).find('.serversku').each(function() {
			$(this).remove();
		});
	}

	function clearFailure() {
		var errorContainer = document.getElementById("ErrorPanelDiv");
		errorContainer.innerHTML = '';
		hideContainer('ErrorPanelDiv');
		var successContainer = document.getElementById("SuccessPanelDiv");
	    successContainer.innerHTML = '';
	    hideContainer('SuccessPanelDiv');
		$("#DataResults").html('');
		$('.modal-window').removeClass('show').removeClass('modal-window')
				.addClass('hide');
		$('div.modal-overlay').remove();
		
	}

	

	function populatedata(data, skuconfigid) {
		// var json = JSON.stringify(data, undefined, 2);
		if (undefined == data) {
			handleFailure("No ServerHWModel and ServerSku found of SKU: "
					+ skuconfigid, skuconfigid);
			return;
		}

		$('#div-' + skuconfigid).find('.serverhwmodel span').each(function() {
			var val = data.serverhwmodel_0[this.id];
			if (typeof val != 'string') {
				val = "<pre>" + (JSON.stringify(val, undefined, 2)) + "</pre>";
			}
			$(this).html(val);
		});

		$('#div-' + skuconfigid).find('.serversku span').each(function() {
			var val = data.serversku_1[this.id];
			if (typeof val != 'string') {
				val = "<pre>" + (JSON.stringify(val, undefined, 2)) + "</pre>";
			}
			$(this).html(val);
			$(this).addClass("populated");
		});

		for ( var key in data) {
			if (key.startsWith("serversku_") && key != "serversku_1") {
				loadMoreServerSku(data[key], skuconfigid);
			}
		}
	}

	function loadMoreServerSku(serversku, skuconfigid) {
		var $lastRow = $("#div-" + skuconfigid).find('.serversku:last');
		$('#div-serverhwmodel').find('.serversku').each(function() {
			var $clone = $(this).clone();
			$clone.find("span").each(function(){
				$(this).html("");
			});
			$clone.addClass("newRecord")
			$lastRow.after($clone);
			$lastRow = $clone;
		});

		$('#div-' + skuconfigid).find('.serversku span').each(
				function() {
					if($(this).html()==''){
						var val = serversku[this.id];
						if (typeof val != 'string') {
							val = "<pre>" + (JSON.stringify(val, undefined, 2))
									+ "</pre>";
						}
						$(this).html(val);
					}
					
					
				});
	}

	function IsJson(str) {
		try {
			JSON.parse(str);
		} catch (e) {
			return false;
		}
		return true;
	}

	function operatesku(action) {
		$('body').addClass('loading');
		var sku = $('#selector-firmwareNames').val();

		if (sku != null && sku.length > 0) {
			document.forms[0].method = "GET";
			document.forms[0].action = "/reparo/tools/editsku/" + sku
					+ "/action/" + action;
			document.forms[0].submit();
		}
	}

	function syntaxJson(data) {
		try {
			
			var json = data;
			if (typeof json != 'object') {
				json = JSON.parse(data);
			}
			if (typeof json == 'object') {
				
				json = JSON.stringify(json, undefined, 2);
				console.log("json:"+json);
				if(json == 'null' || json == '{}'){
					json = '';
					return json;
				}else{
					return  '<pre>'+json+'</pre>';
				}
				
			}
		} catch (e) {
		}
		return  data;
	}
</script>
