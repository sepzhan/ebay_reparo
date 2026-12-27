<%@page import="java.util.Map" %>
<%@page import="java.util.Collections" %>
<%@page import="java.util.HashMap" %>
<%@page import="java.util.ArrayList" %>
<%@page import="java.util.TreeSet" %>
<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.api.data.Entity" %>
<%@page import="com.ebay.cloud.reparo.api.data.EntityResult" %>
<%@page import="com.ebay.cloud.reparo.db.mongo.data.CalendarSchedule" %>
<%@page import="java.text.SimpleDateFormat" %>

<%@page import="com.ebay.cloud.reparo.auth.EbayLdap" %>
<%@page import="com.ebay.cloud.reparo.domainconfig.DomainConfigManager" %>
<%@page import="com.ebay.cloud.reparo.domainconfig.DomainConfig" %>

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
    <jsp:param name="header" value="techrefreshinsight" />
</jsp:include>

<link rel="stylesheet" href="/css/bootstrapStyle/bootstrapStyle.css" type="text/css">
<link rel="stylesheet" href="/css/splitview/splitview.common.min.css" />
<link rel="stylesheet" href="/css/splitview/splitview.default.min.css" />
<link rel="stylesheet" href="/css/ocean-blue.min.css" />

<style type="text/css">
    .iconexpand {
	    background: url('/img/expandall.png');
	    height: 20px;
	    width: 20px;
	    display: block;
	}
	.iconcollapse {
	    background: url('/img/collapseall.png');
	    height: 20px;
	    width: 20px;
	    display: block;
	}
	.iconcheck {
	    background: url('/img/checkall.png');
	    height: 20px;
	    width: 20px;
	    display: block;
	}
	.iconuncheck {
	    background: url('/img/uncheckall.png');
	    height: 20px;
	    width: 20px;
	    display: block;
	}
	
	img{
        max-width: 100%;
        max-height: 100%;
        display: block; /* remove extra space below image */
    }
    .box{
        width: 12px;        
        border: 0;
        cursor:pointer;
    }    
    
</style>
<!-- <script src="/js/splitview/jquery.min.js"></script>
 -->
<!-- <script src="/js/splitview/splitview.all.min.js"></script>
 -->
<script src="/js/tab.all.min.js"></script>

 
<style>
	a:hover { COLOR: white; TEXT-DECORATION: none; font-weight: none }
	.level0:hover a {
	  COLOR: blue; TEXT-DECORATION: none!important;
	}
    .button-container {
        padding-top: 1em;
        text-align: right;
    }
    
    .k-tabstrip .k-content {
        padding: 5px;
        border-width: 1px;
        margin: 0 0 0;
        border-color: #3473A7;
    }
    
    .k-tabstrip-items-wrapper {
	    border-color: #3473A7;
	}
    
    .k-tabstrip-top>.k-content{
    	border-top-color: transparent!important
    }
    
    .k-tabstrip-items-wrapper .k-item.k-active{
    	border: 1px solid;
        border-color: #3473A7;
        /* background-color: white; */
    }
    
    .k-tabstrip-items-wrapper .k-item{
    	border-bottom-width: 1px solid;
        border-bottom-color: #3473A7;
    }
    
    
    .k-tabstrip .k-tabstrip-items li .k-link {
        padding-right: 0.46em;
        color: #3473A7;
    }

    .k-tabstrip .k-tabstrip-items li .k-link[data-type='remove'] {
        padding-left: 0.46em;
    }

    .k-tabstrip .k-tabstrip-items li .k-link .k-icon {
        margin: 0;
    }

    .k-tabstrip .k-tabstrip-items li .k-link .k-icon:hover {
        color: red;
    }

    .k-tabstrip .demo-section {
        padding-top: 10px;
        padding-bottom: 10px;
    }

    #hint {
        border: none;
    }

    #hint .k-tabstrip-items {
        padding: 0;
    }
</style>  


<%
String domain = "";
try{
	String user = (String)request.getAttribute(LoginUtil.AUTH_COOKIE_NAME);
	if (StringUtils.containsIgnoreCase("svenumbaka,knikolov,_REPARO_ADMIN,jingpli,jpickard", user)) {
		domain = "all";
	}else{
		List<DomainConfig> domainConfigs = DomainConfigManager.getInstance().getDomainConfigs(user);
		for(DomainConfig df: domainConfigs) {
			domain+=(df.getDomainName()+",");
		}
	}
}catch(Exception ignore){}

%>



<script type="text/javascript" src="/js/ztree/jquery.ztree.core.js"></script>
<script type="text/javascript" src="/js/ztree/jquery.ztree.excheck.js"></script>
<script type="text/javascript" src="/js/ztree/jquery.ztree.exedit.js"></script>
<SCRIPT type="text/javascript">
     var setting = {
         view: {
             addHoverDom: addHoverDom,
             removeHoverDom: removeHoverDom,
             selectedMulti: false
         },
         check: {
             enable: true
         },
         data: {
             simpleData: {
                 enable: true
             }
         },
         edit: {
             enable: false
         },
         callback: {
             onClick: onClickNodes,
             onExpand: addChildNodesSync,
             onCheck: onCheck,
         }

     };


     $(document).ready(function() {
    	 $.ajax({
	        	type:"GET",
	        	data: null,
             url :"/reparo/lcmstatus/techrefresh/none",
             contentType: "application/json",
	   	        success:function(data){
	             	if(data.status.statusCode == 200) {
	             		//alert(JSON.stringify(data.filter));  
	             		$('#totalcount').html('Pending Racks: '+data.filter);
	             		$.fn.zTree.init($("#treeDemo"), setting, data.result.result);
	                 }else{
	                 	alert('tech refresh racks loading failed');   
	                 } 
	             },
	             complete: function(XMLHttpRequest, textStatus){
	                 
	             },
	             error: function(){
	            	 alert("tech refresh racks loading failed");
	             }
	        });
    	 
    	 $('#top-pane-left').kendoSplitter({
    		 orientation: 'vertical',
    		 
      		  panes: [
      		 
      		    {collapsible: false, size: '8%'},
      		 
      		    {collapsible: false, resizable: false},
      		    
      		  	{collapsible: false, size: '17%'},
      		 
      		  ]
      		 
      		});
    	 
    	 $('#top-pane').kendoSplitter({
    		 
   		  panes: [
   		 
   		    {collapsible: true},
   		 
   		    {collapsible: true, size: '57%'}
   		 
   		  ]
   		 
   		});
    	 
    	 $('#splitter').kendoSplitter({
    		 
    		  orientation: 'vertical',
    		 
    		  panes: [
    		 
    		    {collapsible: true},
    		 
    		    {collapsible: true, size: '16%'}
    		 
    		  ]
    		 
    		});

    	 
    	 //alert($('#sTable'));
         $('#sTable').tablesorter({sortList: [[0,1]]});
         //alert(34);
         
     });
     
     
     
     var expanded = true;
     function expandAll() {
    	 var zTree = $.fn.zTree.getZTreeObj("treeDemo");
    	 zTree.expandAll(expanded);
    	 if(expanded){
    		 expanded = false;
    	 }else{
    		 expanded = true;
    	 }
     }
     
     var checked = true;
     function checkAll() {
    	 var zTree = $.fn.zTree.getZTreeObj("treeDemo");
    	 var nodes = zTree.getNodes();
    	 var i;
    	 for (i = 0; i < nodes.length; i++) {
    		 if(nodes[i].pid==0){
    			 //alert(nodes[i].name);
    			 zTree.checkNode(nodes[i], checked, true, true);
    		 }
    		
    	 }
    	 if(checked){
    		 checked = false;
    	 }else{
    		 checked = true;
    	 }
     }
     
     
     function refreshContent() {
    	 $('#domain').prop('disabled', 'disabled');
    	 $('#alerttype').prop('disabled', 'disabled');
    	 $('#healthstatus').prop('disabled', 'disabled');
    	 $('#totalcount').html('Loading...');
    	 $.fn.zTree.init($("#treeDemo"), setting, []);
    	 $.ajax({
	        	type:"GET",
	        	data: null,
          url :"/reparo/lcmstatus/techrefresh/"+$('#domain').val(),
          contentType: "application/json",
	   	        success:function(data){
	             	if(data.status.statusCode == 200) {
	             		//alert(JSON.stringify(data.result.result));  
	             		$('#totalcount').html('Pending Racks: '+data.filter);
	             		$.fn.zTree.init($("#treeDemo"), setting, data.result.result);
						var zTree = $.fn.zTree.getZTreeObj("treeDemo");
						var nodes = zTree.getNodes();
						var i;
						for (i = 0; i < nodes.length; i++) {
						 if(nodes[i].pid==0){
							 //alert(nodes[i].name);
							 addChildNodes("treeDemo", nodes[i]);
							 //zTree.expandNode(nodes[i], expanded, true, true);
							 //alert(123);
						 }
						}
	                 }else{
	                 	alert('racks loading failed');  
	                 	$('#totalcount').html('Pending Racks: 0');
	                 } 
	             	 $('#domain').prop('disabled', false);
	             	 $('#alerttype').prop('disabled', false);
	             	 $('#healthstatus').prop('disabled', false);
	             },
	             complete: function(XMLHttpRequest, textStatus){
	            	 
	             },
	             error: function(){
	            	 $('#totalcount').html('Pending Racks: 0');
	                 alert("techrefresh racks loading failed");
	                 $('#domain').prop('disabled', false);
	                 $('#alerttype').prop('disabled', false);
	                 $('#healthstatus').prop('disabled', false);
	             }
	        });
    	 $('#sTable').find("tr:gt(0)").remove();
     }
     
     function executeActions() {
    	 var zTree = $.fn.zTree.getZTreeObj("treeDemo");
    	 var nodes = zTree.getCheckedNodes();
    	 var i;
    	 $('#assets').val("");
    	 for (i = 0; i < nodes.length; i++) {
    		 if(nodes[i].pid!='0'){
    			 //alert(nodes[i].id);
    			 if($('#assets').val() != '') {
			  	  	$('#assets').val($('#assets').val()+","+nodes[i].id);
			  	 }else{
			  	  	$('#assets').val(nodes[i].id);  
			  	 }
    		 }
    	 }
    	 if(!$('#assets').val()){
    	 	alert('Please enter one or more assets');
			return false;
    	 }
    	 var jobname = $('#jobname').val();
    	 if (jobname == "-1") {
 			alert("Please select a job option.");
 			return false;
 		 }
    	 
    	 var reason = $('#reason').val();
    	 if (!reason) {
  			alert("Please input the Reason/Ticket(CR/RESTR)");
  			return false;
  		 }
    	 
    	 var owner = $('#owner').val();
    	 var data = $("#mainform").serializeArray();

    	 $('#exebtn').val('Executing...');
    	 $('#exebtn').prop('disabled', true);
    	 
         //alert(JSON.stringify(objectifyForm(data)));
         $.ajax({
             type:"POST",
             url :"/reparo/tools/executejobinbulk2?output=json",
             data: JSON.stringify(objectifyForm(data)),
             contentType: "application/json",
             beforeSend:function(){
                
             },
             success:function(data){
             	if(data.status.statusCode == 200) {
             		//alert(JSON.stringify(data))
             		if(data.status.statusCode == 200) {
             			for(index in data.result.result) {
    		    			console.log(data.result.result[index]);
    		    			var jobinfo = data.result.result[index];
    		    			var assetId = jobinfo._name;
    		    			var jobId = jobinfo.jobid;
    		    			//alert(assetId+jobId);
    		    			$("#job_"+assetId).html("<a href='"+jobId+"'>RUNNING</a>");
    		    			$("#resultpane").append("<br/>"+assetId+" kicked off job successfully: <a href='"+jobId+"'>"+jobId.substring(jobId.lastIndexOf('/')+1)+"</a>");
    		    		}
                    }else{
                    	alert('job kick off failed: '+data.status.message);              	
                    } 
                 }else{
                 	alert('job kick off failed');              	
                 } 
             	$('#exebtn').val('Execute');
             	$('#exebtn').prop('disabled', false);
             },
             complete: function(XMLHttpRequest, textStatus){
            	 $('#exebtn').val('Execute');
            	 $('#exebtn').prop('disabled', false);
             },
             error: function(){
            	 $('#exebtn').val('Execute');
            	 $('#exebtn').prop('disabled', false);
             }
          });

     }

     var newCount = 1;

     
     function objectifyForm(formArray) {
   	    //serialize data function
   	    var returnArray = {};
   	    for (var i = 0; i < formArray.length; i++){
   	        returnArray[formArray[i]['name']] = formArray[i]['value'];
   	    }
   	    return returnArray;
   	 }
     
     function onClickNodes(event, treeId, treeNode) {
    	 var zTree = $.fn.zTree.getZTreeObj("treeDemo");
    	 var node = zTree.getNodeByTId(treeNode.tId);
    	 if(node.pid!='0'){
    	 	window.open('https://reparo.stratus.ebay.com/reparo/assets/'+node.pid+'/'+node.id, node.id); 
    	 }else{
    		openrackbftrend(node.id);
     	 	//window.open('https://reparo.stratus.ebay.com/reparo/racks/'+node.id, node.id); 
    	 }
     }
     
     function addChildNodes(treeId, treeNode) {
    	 //alert(124);
    	 //alert($('#domain').val());
    	 var zTree = $.fn.zTree.getZTreeObj(treeId);
    	 var node = zTree.getNodeByTId(treeNode.tId);
    	 if(node.pid=='0'){
    	 //alert(JSON.stringify(node)); 
	    	if (node.children == null || node.children == "undefined") {
	   	        $.ajax({
	   	        	type:"GET",
	   	        	data: null,
	                url :"/reparo/lcmstatus/alerts/"+$('#domain').val()+"/"+$('#alerttype').val()+"/"+$('#healthstatus').val()+"/"+node.id,
	                contentType: "application/json",
		   	        success:function(data){
		             	if(data.status.statusCode == 200) {
		             		//alert(JSON.stringify(data.result.result));  
		             		zTree.addNodes(treeNode, data.result.result, true);
		                 }else{
		                 	alert('delete schedule failed ');              	
		                 } 
		             },
		             complete: function(XMLHttpRequest, textStatus){
		                 
		             },
		             error: function(){
		                 
		             }
	   	        });
	   	    }
    	}
   	 	//var nodes = zTree.getCheckedNodes();
    	//alert(224);
     }
     
     function addChildNodesSync(event, treeId, treeNode) {
    	 //alert(124);
    	 //alert(JSON.stringify(treeNode));
    	 //alert($('#domain').val());
    	 var zTree = $.fn.zTree.getZTreeObj(treeId);
    	 var node = zTree.getNodeByTId(treeNode.tId);
    	 if(node.pid=='0'){
    	 //alert(JSON.stringify(node)); 
	    	if (node.children == null || node.children == "undefined") {
	   	        $.ajax({
	   	        	type:"GET",
	   	        	data: null,
	                url :"/reparo/lcmstatus/alerts/"+$('#domain').val()+"/"+$('#alerttype').val()+"/"+$('#healthstatus').val()+"/"+node.id,
	                contentType: "application/json",
		   	        success:function(data){
		             	if(data.status.statusCode == 200) {
		             		//alert(JSON.stringify(data.result.result));  
		             		zTree.addNodes(treeNode, data.result.result);
		                 }else{
		                 	alert('delete schedule failed ');              	
		                 } 
		             },
		             complete: function(XMLHttpRequest, textStatus){
		                 
		             },
		             error: function(){
		                 
		             },
		             async: false
	   	        });
	   	    }
    	}
   	 	//var nodes = zTree.getCheckedNodes();
    	//alert(224);
     }
     function onCheck(event, treeId, treeNode) {
    	 //alert(JSON.stringify($.fn.zTree));
    	 var zTree = $.fn.zTree.getZTreeObj(treeId);
    	 //alert(zTree);
    	 if(treeNode.checked && treeNode.pid=='0' && (treeNode.children == null || treeNode.children == "undefined")){
    		addChildNodesSync(event, treeId, treeNode);
    	 	$.each(treeNode.children, function(index, sNode){
    	 		zTree.checkNode(sNode, true, true, true);
    	    });
    	 	//var nodes = zTree.getChildNodes(treeNode);
    	 	//alert(nodes);
    	 	//var i;
       	 	//for (i = 0; i < nodes.length; i++) {
       	 	//	nodes[i].checked = true;
       	 	//}
    	 	
    	 }
    	 var nodes = zTree.getCheckedNodes();
    	 $('#sTable').find("tr:gt(0)").remove();
    	 var i;
    	 for (i = 0; i < nodes.length; i++) {
    		 if(nodes[i].pid!='0'){
    			//alert(JSON.stringify(nodes[i]));
        	 	$('#sTable tbody').append('<tr style="font-size:12px"><td>'+nodes[i].pid+'</td><td>'+nodes[i].name+'</td><td>'+nodes[i].adminstatus+'</td><td>'+nodes[i].status+'</td><td>'+nodes[i].ticket+'</td><td id="job_'+nodes[i].id+'">None</td></tr>');
    		 }
    	 }
    	 $('#sTable').trigger("update");
    	 //alert(JSON.stringify(nodes)); 
    	 
         return false;
     }
     function addHoverDom(treeId, treeNode) {
    	 if(treeNode.pid=='0'){
    		 return false;
    	 }
         var sObj = $("#" + treeNode.tId + "_span");
         //alert($("#addBtn_" + treeNode.tId).length);
         if (treeNode.editNameFlag || $("#addBtn_" + treeNode.tId).length > 0) return;
         var addStr = "<span style='margin-right:-2' class='button info' id='addBtn_" + treeNode.tId +
             "' title='open alert details' onfocus='this.blur();'></span><span style='margin-right:-3' class='button add' id='infoBtn_" + treeNode.tId +
             "' title='open ipmi console' onfocus='this.blur();'></span>";
         sObj.after(addStr);
         var btn = $("#addBtn_" + treeNode.tId);
         if (btn) btn.bind("click", function() {
        	 
        	 
        	 var tabstrip = jQuery('#tabstrip').data("kendoTabStrip");
        	 
        	 let i = 0;
        	 while (i < tabstrip.items().length) {
        		 if(treeNode.id+"(D)"==tabstrip.items()[i].textContent){
        			 //alert('111');
        			 tabstrip.select(i);
        			 return false;
        		 }
        	     i++;
        	 }
        	 
        	 var lastIndex = tabstrip.items().length;
             /* tabstrip.insertAfter([{
                 text: treeNode.id,
                 closable: true,
                 //content: "New Tab content " + treeNode.id
                 contentUrl: "/reparo/smartProxyApi/smartProxyConsole2/"+treeNode.id
             }], tabstrip.items()[lastIndex - 1]); */
             tabstrip.append({
                 text: treeNode.id+'(D)',
                 encoded: false,
                 /* contentUrl: "/reparo/assets/"+treeNode.pid+"/"+treeNode.id+"/new" */
                 contentUrl: "/reparo/v2/heatmap/metricsdetail/"+treeNode.id+"/new"
             });
         	 $(".k-last > .k-link").append("<span data-type='remove' class='k-link'><span class='k-icon k-i-x'></span></span>");
         	tabstrip.select(tabstrip.items().length-1);
            return false;
         });
         var btn = $("#infoBtn_" + treeNode.tId);
         //alert("/reparo/assets/"+treeNode.pid+"/"+treeNode.id+"/new");
         if (btn) btn.bind("click", function() {
        	 
        	 
        	 var tabstrip = jQuery('#tabstrip').data("kendoTabStrip");
        	 
        	 let i = 0;
        	 while (i < tabstrip.items().length) {
        		 if(treeNode.id==tabstrip.items()[i].textContent){
        			 //alert('111');
        			 tabstrip.select(i);
        			 return false;
        		 }
        	     i++;
        	 }
        	 
        	 var lastIndex = tabstrip.items().length;
             /* tabstrip.insertAfter([{
                 text: treeNode.id,
                 closable: true,
                 //content: "New Tab content " + treeNode.id
                 contentUrl: "/reparo/smartProxyApi/smartProxyConsole2/"+treeNode.id
             }], tabstrip.items()[lastIndex - 1]); */
             tabstrip.append({
                 text: treeNode.id,
                 encoded: false,
                 contentUrl: "/reparo/smartProxyApi/smartProxyConsole2/"+treeNode.id
             });
         	 $(".k-last > .k-link").append("<span data-type='remove' class='k-link' onclick=\"closeSession2('"+treeNode.id+"')\"><span class='k-icon k-i-x'></span></span>");
         	 tabstrip.select(tabstrip.items().length-1);
            return false;
         });
     };

     function removeHoverDom(treeId, treeNode) {
         $("#addBtn_" + treeNode.tId).unbind().remove();
         $("#infoBtn_" + treeNode.tId).unbind().remove();
     };
     
     function closeSession2(assetid){
    	 //alert(assetid);
    	 //alert(eval('sessionId_'+assetid));
    	 if(eval('sessionId_'+assetid)){
	         $.ajax({
	             url:'/reparo/smartproxy/close',
	             contentType:"application/json",
	             type: 'POST',
	             data: eval('sessionId_'+assetid),
	             dataType : 'JSON',
	             cache : false,
	             success:function(data){
	                 onclose();
	             },
	             error:function(){
	             }
	         });
    	 }
         if(eval('interval_'+assetid)){
             clearInterval(eval('interval_'+assetid));
         }
     }
     
     function openrackbftrend(rackid) {
    	 var tabstrip = jQuery('#tabstrip').data("kendoTabStrip");
    	 let i = 0;
    	 while (i < tabstrip.items().length) {
    		 //alert(rackid);
    		 if(rackid==tabstrip.items()[i].textContent){    			 
    			 tabstrip.select(i);
    			 return false;
    		 }
    	     i++;
    	 }
    	 
    	 var lastIndex = tabstrip.items().length;
         tabstrip.append({
             text: rackid,
             encoded: false,                          
             contentUrl: "/reparo/v2/heatmap/breakfixtrend/"+rackid
         });
     	 $(".k-last > .k-link").append("<span data-type='remove' class='k-link'><span class='k-icon k-i-x'></span></span>");
     	tabstrip.select(tabstrip.items().length-1);
        return false;
     }
     
     
</SCRIPT>
    
  
    
<div id="splitter" style="height:950">
 
    <div id="top-pane">
    	<div id="top-pane-left">
		    <div>
		    	<table border=0 width="100%">
					<tr width="100%">
						<td colspan=1>&nbsp;<a href="/dashboard/tools/domain_config_editor.jsp"><font color='ED6F34' size='5'><b>Techrefresh</b></font></a>
						<select id="domain"
							style="width: 85px; margin-top: 2px; margin-bottom: 8px;"
							onchange="refreshContent();">
								<option value="none" selected >- select -</option>
								<% if (StringUtils.containsIgnoreCase(domain,"all")) { %>
									<option value="ZOOM">ZOOM</option>
									<option value="ZSTORE">ZSTORE</option>
									<option value="NUDATA">NUDATA</option>
									<option value="HADOOP">HADOOP</option>
									<option value="AI">AI</option>
									<option value="All">All</option>
								<%}else { 
									if (StringUtils.containsIgnoreCase(domain,"ZOOM")) { %>
										<option value="ZOOM">ZOOM</option>
									<%}
									if (StringUtils.containsIgnoreCase(domain,"ZSTORE")) { %>
									<option value="ZSTORE">ZSTORE</option>
									<%}
									if (StringUtils.containsIgnoreCase(domain,"NUDATA")) { %>
									<option value="NUDATA">NUDATA</option>
									<%}
									if (StringUtils.containsIgnoreCase(domain,"HADOOP")) { %>
									<option value="HADOOP">HADOOP</option>
									<%}
									if (StringUtils.containsIgnoreCase(domain,"AI")) { %>
									<option value="AI">AI</option>
									<%}
								  }%>
						</select>
						<select id="alerttype" 
							style="width: 100px; margin-top: 2px; margin-bottom: 8px; display:none"
							onchange="refreshContent();">
								<option value="disk">Disk Alert</option>
								<option value="mem">Memory Alert</option>
								<option value="cpu">CPU Alert</option>
								<option value="lom">LOM Alert</option>
								<option value="battery">Battery Alert</option>
								<option value="mb">Mainboard Alert</option>
								<option value="raid">Raid Alert</option>
								<option value="psu">PSU Alert</option>
								<option value="sku">SKU Alert</option>
								<option value="gpu">GPU Alert</option>
								<option value="nic">NIC Alert</option>
								<option value="any">All Alerts</option>
								<option value="all" selected>All Assets</option>
						</select>
						<select id="healthstatus" 
							style="width: 100px; margin-top: 2px; margin-bottom: 8px; display:none"
							onchange="refreshContent();">
								<option value="healthy">Healthy</option>
								<option value="maintenance">Maintenance</option>
								<option value="onboarding">OnBoarding</option>
								<option value="techrefresh">TechRefresh</option>
								<option value="All" selected>All</option>
						</select>
						&nbsp;<input id="search" type="text" name="search" style="width: 170px;margin-top: 4px;height:30px;" placeholder="assetid/hostname/rackid" required>
						</td>
					</tr>
					
				</table>
		    
		    </div>
		    <div>
				<table border=0 width="100%">
					<tr><td id="totalcount" nowrap>Pending Racks: 0</td>
					<td align="left" nowrap>
					&nbsp;&nbsp;&nbsp;|&nbsp;&nbsp;
					</td>
					<td align="left" width="5%">
					<div class="box">
				        <img src="/img/expandall.png" onclick="expandAll();">
				    </div>
					</td>
					
					<td align="left" width="100%" onclick="">
					<div class="box">
				        <!-- <img src="/img/checkall.png"> -->
				    </div>
					</td>
					
					
					</tr>
					<tr width="100%" height="1780px" valign="top" >
						<td width="100%" colspan=4><ul id="treeDemo" class="ztree"></ul></td>
					</tr>
				</table>
			</div>
			<div>
				<form id="mainform">
				<input type="hidden" name="AssetIDs" id="assets" >
		    	<table border=0 width="100%">
					<tr width="100%">
						<td colspan=1>Action: <select id="jobname" name="job" style="width: 250px;height:20px;">
			            <option value="-1">--select one--</option>
			            <option value="registerasset">Bootstrap Asset Job</option>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			                <option value="unbootstrap">UnBootstrap Asset Job</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
			                <option value="flipstatushv">Modify Status(Health,Admin,Asset)</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
			                <option value="setmanagedby">Modify ManagedBy</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			                <option value="fixnodelomrecursive">Fix Lom</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISSU)) ||
			            		"true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN)) ) { %>
			                <option value="hwvalidate">Hardware Validation</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			                <option value="powercycle">Powercycle Asset</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			                <option value="poweroff">Poweroff Asset</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			                <option value="poweron">Poweron Asset</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			                <option value="pxeboot">Pxeboot Asset</option>
			            <% } %>   
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
			                <option value="fixasset">Fix Asset</option>
			            <% } %> 
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISCORE))) { %>
			                <option value="reboothv">Reboot Server</option>
			            <% } %>
			            <%if ("true".equals(request.getAttribute(LoginUtil.AUTH_ISADMIN))) { %>
			                <option value="canceljob">Cancel Job(Owner Only)</option>
			            <% } %>
			            </select>
			            &nbsp;&nbsp;Input: <input id="reason" type="text" name="reason" style="width: 230px;height:20px;" placeholder="Reason/Ticket(CR/RESTR)" required>
		            
		            </td></tr>
		            
		            <tr><td>
		            
			            <div style="display:none;" id="flipstatusconditional">
				        <table border=0>
				        <tr valign=top><td>Health Status
				            <select id="healthstatus" name="healthstatus" style="width: 100px;height:20px;">
				            <option value="">-NoChange-</option>
				            <% for (StateServerUtil.HEALTHSTATUS status : StateServerUtil.HEALTHSTATUS.values()) {%>
				                 <option value="<%=status.toString()%>"><%=status.toString()%></option>
				            <% } %>
				        </select>
				        </td>
				        <td>&nbsp;&nbsp;&nbsp;Admin Status
				            <select id="adminstatus" name="adminstatus" style="width: 100px;height:20px;">
				            <option value="">-NoChange-</option>
				            <% for (StateServerUtil.ADMINSTATUS status : StateServerUtil.ADMINSTATUS.values()) {%>
				                 <option value="<%=status.toString()%>"><%=status.toString()%></option>
				            <% } %>
				        </select>
				        </td>
				        <td>&nbsp;&nbsp;&nbsp;Asset Status
				            <select id="assetstatus" name="assetstatus" style="width: 100px;height:20px;">
				            <option value="">-NoChange-</option>
				            <% for (StateServerUtil.ASSETSTATUS status : StateServerUtil.ASSETSTATUS.values()) {%>
				                 <option value="<%=status.toString()%>"><%=status.toString()%></option>
				            <% } %>
				        </select>
				        </td></tr>
				        </table>
				        </div>
				        
				        <div style="display:none;" id="flipmanagedbyconditional">
				        <table border=0 cellpadding=2 cellspacing=2>
				        <tr valign=top><td>Managed By</td><td>
				            <select id="owner" name="owner" style="width: 100px;height:20px;">            
					            <option value="tess" selected>Tess</option>
					            <option value="ironic">Ironic</option>
					            <option value="stratus">Stratus</option>
				        	</select>
				        </td></tr>        
				        </table>
				        </div>
				        
		            </td></tr>
					
				</table>
				<input class="btn btn-primary" style="position:relative;top:1px;width:180px" id="exebtn" value="Execute" onclick="executeActions();">
		    	</form>
		    </div>
		</div>
		
		
		
		<div id="example">
	    <div class="demo-section wide">
	        <div id="tabstrip" style="height: 100vh"></div>
	        <p class="button-container">
	            
	        </p>
	    </div>
	
	    <script>
		    var count = 0;
		    $('#search').keydown(function (e) {
		   	    if (e.keyCode == 13) {
		   	    	//alert(count++);
		   	    	//alert(1234);
		   	    	 
		   	    	 var zTree = $.fn.zTree.getZTreeObj("treeDemo");
		   	    	 var nodes = zTree.getNodes();
			       	 var i;
			       	 var loading = false;
			       	 for (i = 0; i < nodes.length; i++) {
			       		 if(!nodes[i].fetched){
			       			nodes[i].fetched = true;
			       		 }else{
			       			 //alert(nodes[i].fetched);
			       			 break;
			       		 }
			       		 if(nodes[i].pid==0 && (nodes[i].children == null || nodes[i].children == "undefined")){
			       			 loading = true;
			       			 addChildNodes("treeDemo", nodes[i]);
			       		 }
			       		 
			       	 }
			       	 if(loading){
			       		setTimeout(function(){ 
			       			//alert(1111);
			       			 var nodes = zTree.getNodesByParamFuzzy("name", $('#search').val(), null);
					      	 var i;
					      	 for (i = 0; i < nodes.length; i++) {
					      		zTree.selectNode(nodes[i],true);
					      		return;
					      	 }
			       			 var nodes = zTree.getNodesByParamFuzzy("id", $('#search').val(), null);
					      	 var i;
					      	 for (i = 0; i < nodes.length; i++) {
					      		zTree.selectNode(nodes[i],true);
					      		return;
					      	 }
					      	 alert("'"+$('#search').val()+"' not found.");
					      	//alert(2222);
			       	    }, 3000); 
			       		//alert(12555);
			       	 }else{
			       		 var nodes = zTree.getNodesByParamFuzzy("name", $('#search').val(), null);
				      	 var i;
				      	 for (i = 0; i < nodes.length; i++) {
				      		zTree.selectNode(nodes[i],true);
				      		return;
				      	 }
			       		 var nodes = zTree.getNodesByParamFuzzy("id", $('#search').val(), null);
				      	 var i;
				      	 for (i = 0; i < nodes.length; i++) {
				      		zTree.selectNode(nodes[i],true);
				      		return;
				      	 }
				      	 alert("'"+$('#search').val()+"' not found.");
			       	 }
			       	 
			      	 
		   	    }
		     })
		     
	        var tabstrip;
	        var createTabStrip = function () {
	            tabstrip = $("#tabstrip").kendoTabStrip({
	                animation: false,
	                dataTextField: "text",
	                dataContentField: "content",
	                dataSource: [
	                    {
	                        text: "Selected",
	                        content: "<html><div class='resultdata'><table id='sTable' class='tablesorter table table-striped table-condensed'><thead><tr style='font-size:12px'><th>Rack</th><th>Node/Asset(Unprovisioned)</th><th>Admin Status</th><th>Health Status</th><th>Ticket</th><th>Job</th></tr></thead><tbody></tbody></table></div><script><\/script></html>"
	                    }
	                ]
	            }).data("kendoTabStrip");
	            
	        };
	
	        var configureSortable = function () {
	            $("#tabstrip ul.k-tabstrip-items").kendoSortable({
	                filter: "li.k-item",
	                axis: "x",
	                container: "ul.k-tabstrip-items",
	                hint: function (element) {
	                    return $("<div id='hint' class='k-widget k-tabstrip'><ul class='k-tabstrip-items k-reset'><li class='k-item k-active k-tab-on-top'>" + element.html() + "</li></ul></div>");
	                },
	                start: function (e) {
	                    tabstrip.activateTab(e.item);
	                },
	                change: function (e) {
	                    var tabstrip = $("#tabstrip").data("kendoTabStrip"),
	                        reference = tabstrip.tabGroup.children().eq(e.newIndex);
	
	                    if (e.oldIndex < e.newIndex) {
	                        tabstrip.insertAfter(e.item, reference);
	                    } else {
	                        tabstrip.insertBefore(e.item, reference);
	                    }
	                }
	            });
	        };
	
	        var configureCloseTab = function () {
	            var tabsElements = $('#tabstrip li[role="tab"]');
	            tabsElements.append('<span data-type="remove" class="k-link"><span class="k-icon k-i-x"></span></span>');
	
	            tabstrip.tabGroup.on("click", "[data-type='remove']", function (e) {
	                e.preventDefault();
	                e.stopPropagation();
	
	                var item = $(e.target).closest(".k-item");
	                tabstrip.remove(item.index());
	
	                if (tabstrip.items().length > 0 && item.hasClass('k-active')) {
	                    tabstrip.select(0);
	                }
	            });
	        };
	
	        createTabStrip();
	        configureSortable();
	        tabstrip.select(0);
	        configureCloseTab();
	
	        $("#resetButton").kendoButton({
	            themeColor: "primary",
	            click: function (e) {
	                tabstrip.destroy();
	                $("#tabstrip").empty();
	                createTabStrip();
	                configureSortable();
	                tabstrip.select(0);
	                configureCloseTab();
	            }
	        });
	        
	        $('#jobname').on('change', function () {
	    		if (this.value == 'flipstatushv') {
	    	    	$("#flipstatusconditional").show();
	    		} else {
	    	    	$("#flipstatusconditional").hide();
	    		}
	    		
	    		if (this.value == 'setmanagedby') {
	    	    	$("#flipmanagedbyconditional").show();
	    		} else {
	    	    	$("#flipmanagedbyconditional").hide();
	    		}
	    		
	    	});
	        
	    </script>
	
	    
		</div>
		
	</div>
	 
	<div id="resultpane">Console Panel
		
	
	</div>
 
</div>


<%@include file="../../apifooter.jsp"%>
