<%@page import="org.apache.commons.lang.StringUtils"%>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult"%>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResponse"%>
<%@page import="com.ebay.cloud.reparo.api.data.Entity"%>
<%@page import="com.ebay.cloud.reparo.auth.LoginUtil"%>
<%@page import="java.util.List"%>
<%@page import="java.util.ArrayList"%>
<%@page import="java.net.URLEncoder"%>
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
			<i class="icon-barcode"></i> Keystone Token <span
				style="float: right"> </span>
		</div>
		<div class="box-table">
			<div class="content-inner">
				<a class="genareate-keystone-token" data-toggle="modal"
					href="#generateKeystoneTokenModal" role="menuitem" tabindex="-1">Generate
					Keystone Token Now</a>
			</div>
		</div>
	</div>
</div>

<%@include file="../../apifooter.jsp"%>

<div id="generateKeystoneTokenModal" class="modal hide fade"
	tabindex="-1" role="dialog" aria-labelledby="myModalLabel"
	aria-hidden="true">
	<div class="modal-header">
		<button type="button" class="close" data-dismiss="modal"
			aria-hidden="true">&times;</button>
		<h3 id="generateKeystoneTokenModalLabel">Generate Keystone Token</h3>
	</div>
	<div class="modal-body">
		<form id="generateKeystoneTokenForm" name="generateKeystoneTokenForm"
			class="form-horizontal" method="post">
			<div class="control-group">
				<label class="control-label" for="test_username">User Name</label>
				<div class="controls">
					<input type="text" id="test_username" name="test_username"
						class="span3 test_username" placeholder="User Name">
				</div>
			</div>
			<div class="control-group">
				<label class="control-label" for="test_password">Password</label>
				<div class="controls">
					<input type="password" id="test_password" name="test_password"
						class="span3 test_password"
						placeholder="Password (Pin + Yubikey/RSA Token)">
				</div>
				<div style="padding: 0px 0px 5px 0px;">
					<span class="label">Result</span>
				</div>
				<div class="tokenGeneratedDiv"></div>
			</div>
		</form>

	</div>
	<div class="modal-footer">
		<button class="btn" data-dismiss="modal">Cancel</button>
		<button class="btn btn-primary" onclick="generate()">Generate</button>
	</div>
</div>


<script type="text/javascript">
	$(document).ready(function() {
		$('#generateKeystoneTokenModal').css({
			'min-width' : '950px',
			'margin-left' : function() {
				return -($(this).width() / 2);
			}
		});

		$(".genareate-keystone-token").click();
	});

	function generate() {
		var plain = {}
		plain['test_username'] = $("#test_username").val();
		plain['test_password'] = $("#test_password").val();
		$
				.ajax({
					type : "POST",
					url : "/reparo/workflow/util/generatekeystonetoken",
					data : JSON.stringify(plain),
					contentType : "application/json",
					beforeSend : function() {
					},
					success : function(data) {
						if (data.status.statusCode == 200) {
							$(".tokenGeneratedDiv").html(
									syntaxJson(data.result.result[0].result));
						} else {
							var info = "<span>Error detected, please check the inputs and retry. Error message: </span><pre>"
									+ data.status.message + "</pre>";
							$(".tokenGeneratedDiv").html(info);
						}
					},
					complete : function(XMLHttpRequest, textStatus) {
						// console.log(textStatus);
						// console.log(XMLHttpRequest.responseText);
					},
					error : function() {
					}
				});
	}

	function syntaxJson(data) {
		try {
			var json = JSON.parse(data);
			if (typeof json == 'object') {
				json = JSON.stringify(json, undefined, 2);
				return "<pre>" + json + "</pre>";
			}
		} catch (e) {
		}
		return "<pre>" + data + "</pre>";
	}
</script>
