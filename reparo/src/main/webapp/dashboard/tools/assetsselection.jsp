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
<%@page import="com.ebay.cloud.reparo.cache.CacheManager" %>
<%@page import="net.sf.json.JSONObject" %>
<%@page import="com.ebay.cloud.reparo.snow.SnowClient" %>


<%@page import="org.apache.commons.lang.StringUtils" %>
<%@page import="com.ebay.cloud.reparo.util.ServletUtils" %>
<%@page import="com.ebay.cloud.reparo.stateserver.StateServerUtil" %>
<%@include file="../../header.jsp"%>
<jsp:include page="../navbar.jsp">
    <jsp:param name="header" value="warmcachevalidation" />
</jsp:include>



<script type="text/javascript">	
	function fnExcelReport()
	{
	    var tab_text="<table border='2px'><tr bgcolor='#87AFC6'>";
	    var textRange; var j=0;
	    tab = document.getElementById('sTable'); // id of table
	
	    for(j = 0 ; j < tab.rows.length ; j++) 
	    {     
	    	if(tab.rows[j].cells[0].firstChild.checked){
	        	tab_text=tab_text+tab.rows[j].innerHTML+"</tr>";
	    	}
	        //tab_text=tab_text+"</tr>";
	    }
	
	    tab_text=tab_text+"</table>";
	    tab_text= tab_text.replace(/<A[^>]*>|<\/A>/g, "");//remove if u want links in your table
	    tab_text= tab_text.replace(/<img[^>]*>/gi,""); // remove if u want images in your table
	    tab_text= tab_text.replace(/<input[^>]*checked[^>]*checked[^>]*>/gi, "yes"); // reomves input params
	    tab_text= tab_text.replace(/<input[^>]*checked[^>]*>/gi, "no"); // reomves input params
	    tab_text= tab_text.replace(/<textarea[^>]*>([^<]*)<\/textarea>/gmi, "$1"); // reomves input params
	
	    var ua = window.navigator.userAgent;
	    var msie = ua.indexOf("MSIE "); 
	
	    if (msie > 0 || !!navigator.userAgent.match(/Trident.*rv\:11\./))      // If Internet Explorer
	    {
	        txtArea1.document.open("txt/html","replace");
	        txtArea1.document.write(tab_text);
	        txtArea1.document.close();
	        txtArea1.focus(); 
	        sa=txtArea1.document.execCommand("SaveAs",true,"Say Thanks to Sumit.xls");
	    }  
	    else                 //other browser not tested on IE 11
	    var blob = new Blob([tab_text], {type : 'application/vnd.ms-excel'});
	    var uri = URL.createObjectURL(blob);
	    var link = document.createElement("a");    
	    link.href = uri;
	    link.style = "visibility:hidden";
	    link.download = "report.xls";
	    document.body.appendChild(link);
	    link.click();
	    document.body.removeChild(link);
	
	}
	
	
	function copyTextToClipboard() {
	  var tab = document.getElementById('sTable'); // id of table
	  var text = '';
      for(j = 0 ; j < tab.rows.length ; j++) 
      {     
    	if(tab.rows[j].cells[0].firstChild.checked){
    		if(text!=''){
    			text = text+','+tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
    		}else{
    			text = tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
    		}
    	}
      
      }
	  var textArea = document.createElement("textarea");
	  textArea.value = text;
	  document.body.appendChild(textArea);
	  textArea.select();

	  try {
	    document.execCommand('copy');	    	    
	  } catch (err) {
	    alert('Unable to copy: '+err);
	  }
	  document.body.removeChild(textArea);
	}
	
	
	function markAllocated() {
		 
		  $("#markbtn").attr("disabled", true);
		  var tab = document.getElementById('sTable'); // id of table
		  var text = '';
		  var uncheckedlist = '';
		  var count = 0;
	      for(j = 0 ; j < tab.rows.length ; j++) 
	      {     
	    	if(tab.rows[j].cells[0].firstChild.checked){
	    		if(text!=''){
	    			text = text+','+tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
	    		}else{
	    			text = tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
	    		}	    			    	
	    		count++;
	    		
	    		try {
	    			if(!tab.rows[j].cells[7].getElementsByTagName("a")[0].innerHTML.includes("PASSED")){
	    				if(uncheckedlist!=''){
	    					uncheckedlist = uncheckedlist+','+tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
	    	    		}else{
	    	    			uncheckedlist = tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
	    	    		}
	    			}
	    			
	    		} catch (ignore) {}
	    	}
	      
	      }
		  if(uncheckedlist!=''){
			  if(!confirm("No recent passed health check job found on asset ["+uncheckedlist+"] , are you sure to continue allocate? ")){
				  $("#markbtn").attr("disabled", false);
				  return;
			  }	
		  }
		  
		  if(text==''){
			  $("#markbtn").attr("disabled", false);
			  alert('please select some assets to mark allocated');			  
			  return;
		  }
		  
		  if(count>1000){
			  $("#markbtn").attr("disabled", false);
			  alert('can not do mark allocated on more than 1000 assets at a time');			  
			  return;
		  }
		  
		  
	      for(j = 0 ; j < tab.rows.length ; j++) 
	      {     
	    	if(tab.rows[j].cells[0].firstChild.checked){	    	
	    		tab.rows[j].cells[9].innerHTML = "UPDATING";	    			    		
	    	}
	      
	      }
		  
	      
		  		  
		  $.ajax({
	          type:"POST",
	          url :"/reparo/tools/markallocated?output=json",
	          data: JSON.stringify({'assetIDs':text}),
	          contentType: 'application/json',
	          beforeSend:function(){
	             
	          },
	          success:function(data){
	        	  if(data.status.statusCode == 200) {
	                var entityList = data.result.result;
	                var arrayLength = entityList.length;
	                for (var i = 0; i < arrayLength; i++) {
	                	
	                	var table = document.getElementById('jobTable');
	                	var row = table.insertRow(1);
	                	var cell1 = row.insertCell(0);
	                	var cell2 = row.insertCell(1);
	                	var cell3 = row.insertCell(2);
	                	var message = entityList[i]['jobid'];	                	
	                	
	                	cell1.innerHTML = entityList[i]['_name'];
	                	cell2.innerHTML = entityList[i]['jobid'];
	                	cell3.innerHTML = "<div id='sDiv_"+entityList[i]['_name']+"'>"+message+"</div>";                	
	                	var asset = entityList[i]['_name'];          		                	
	                	$("#AL_"+asset).html("Yes");	                	
	                	$("#cb_"+asset).prop("checked", false);
	                		                		                		                
	                }
	                if(document.getElementById("jobTable").rows.length>1){
	                	document.getElementById("jobTable").style.display = "none";
	                }else{
	                	document.getElementById("jobTable").style.display = "none";
	                }
	              }else{	            		            	 
	              	alert('mark allocated kickoff failed');
	              	var tab = document.getElementById('sTable');
					for(j = 0 ; j < tab.rows.length ; j++) {     
					  	if(tab.rows[j].cells[0].firstChild.checked){
					  		tab.rows[j].cells[8].innerHTML = "SUBMIT FAILED";	    							  		
					  	}					    
					}
	              }
	        	  
	        	  $("#markbtn").attr("disabled", false);
	        	  
	        	  
	          },
	          complete: function(XMLHttpRequest, textStatus){
	        	  $("#markbtn").attr("disabled", false);
	          },
	          error: function(){
	        	  $("#markbtn").attr("disabled", false);
	        	  var tab = document.getElementById('sTable');
				  for(j = 0 ; j < tab.rows.length ; j++) {     
				   	if(tab.rows[j].cells[0].firstChild.checked){
				  		tab.rows[j].cells[8].innerHTML = "SUBMIT FAILED";	    							  		
				  	}					    
				  }
	          }
	       });
	}
	
	function kickoffFAJ() {
		  $("#chkbtn").attr("disabled", true);
		  var tab = document.getElementById('sTable'); // id of table
		  var text = '';
		  var count = 0;
	      for(j = 0 ; j < tab.rows.length ; j++) 
	      {     
	    	if(tab.rows[j].cells[0].firstChild.checked){
	    		if(text!=''){
	    			text = text+','+tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
	    		}else{
	    			text = tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
	    		}	    			    	
	    		count++;
	    	}
	      
	      }
		  if(text==''){
			  $("#chkbtn").attr("disabled", false);
			  alert('please select some assets to do health check');			  
			  return;
		  }
		  
		  if(count>100){
			  $("#chkbtn").attr("disabled", false);
			  alert('can not do health check on more than 100 assets at a time');			  
			  return;
		  }
		  
		  
		  
	      for(j = 0 ; j < tab.rows.length ; j++) 
	      {     
	    	if(tab.rows[j].cells[0].firstChild.checked){	    	
	    		tab.rows[j].cells[7].innerHTML = "SUBMITTING";	    			    		
	    	}
	      
	      }
		  
		  		  
		  $.ajax({
	          type:"POST",
	          url :"/reparo/tools/bulkfajtest?output=json",
	          data: JSON.stringify({'assetIDs':text}),
	          contentType: 'application/json',
	          beforeSend:function(){
	             
	          },
	          success:function(data){
	        	  if(data.status.statusCode == 200) {
	                var entityList = data.result.result;
	                var arrayLength = entityList.length;
	                for (var i = 0; i < arrayLength; i++) {
	                	
	                	var table = document.getElementById('jobTable');
	                	var row = table.insertRow(1);
	                	var cell1 = row.insertCell(0);
	                	var cell2 = row.insertCell(1);
	                	var cell3 = row.insertCell(2);
	                	var jobid = entityList[i]['jobid'];
	                	if(jobid.indexOf('details/')>0){
	                		jobid = jobid.substring(jobid.indexOf('details/')+8);	                		
	                	}
	                	
	                	cell1.innerHTML = entityList[i]['_name'];
	                	cell2.innerHTML = entityList[i]['jobid'];
	                	cell3.innerHTML = "<div id='sDiv_"+entityList[i]['_name']+"'><a href='/reparo/jobs/details/"+jobid+"'>EXECUTING</a></div>";	                	
	                	var d = new Date();	                	
	                	var result = d.getFullYear()+"-"+(("0" + (d.getMonth() + 1)).slice(-2))+"-"+("0" + d.getDate()).slice(-2) + 
	                	             " "+ ("0" + d.getHours()).slice(-2)+":"+("0" + d.getMinutes()).slice(-2)+":"+
	                	             ("0" + d.getSeconds()).slice(-2);
	                	var asset = entityList[i]['_name'];
	                	$("#JD_"+asset).html(result);
	                	$("#JH_"+asset).html("checking");
	                	$("#JS_"+asset).html("<a href='/reparo/jobs/details/"+jobid+"'>EXECUTING</a>");
	                	$("#cb_"+asset).prop("checked", false);
	                	$("#cb_"+asset).attr("disabled", true);	                	
	                	
	                	/*
	                	window.setInterval(function(asset, jobid) {        		  
	              		  $.get(jobid+"?output=json", function(data){
	              			  //alert(data.result);
	              			  if(typeof data.result === 'undefined' || typeof data.result === null || typeof data.result.result[0] === 'undefined' || typeof data.result.result[0] === null){
	              				result = data.status.status;  
	              			  }else{
	              				result = data.result.result[0].executionStatus+'';  
	              			  }	   
	              			  
	              			  $("#sDiv_"+asset).html(result);
	              			  $("#JS_"+asset).html(result);
	              		  });             		    
	             		  }, 5000, entityList[i]['_name'], entityList[i]['jobid']);*/
	                }
	                if(document.getElementById("jobTable").rows.length>1){
	                	document.getElementById("jobTable").style.display = "none";
	                }else{
	                	document.getElementById("jobTable").style.display = "none";
	                }
	              }else{	            		            	 
	              	alert('health check kickoff failed');
	              	var tab = document.getElementById('sTable');
					for(j = 0 ; j < tab.rows.length ; j++) {     
					  	if(tab.rows[j].cells[0].firstChild.checked){
					  		tab.rows[j].cells[8].innerHTML = "SUBMIT FAILED";	    							  		
					  	}					    
					}
	              }
	        	  
	        	  $("#chkbtn").attr("disabled", false);
	        	  
	        	  
	          },
	          complete: function(XMLHttpRequest, textStatus){
	        	  $("#chkbtn").attr("disabled", false);
	          },
	          error: function(){
	        	  $("#chkbtn").attr("disabled", false);
	        	  var tab = document.getElementById('sTable');
				  for(j = 0 ; j < tab.rows.length ; j++) {     
				   	if(tab.rows[j].cells[0].firstChild.checked){
				  		tab.rows[j].cells[8].innerHTML = "SUBMIT FAILED";	    							  		
				  	}					    
				  }
	          }
	       });
		}
	
	function kickoff() {		
	  var tab = document.getElementById('sTable'); // id of table
	  var text = '';
	  var count = 0;
      for(j = 0 ; j < tab.rows.length ; j++) 
      {     
    	if(tab.rows[j].cells[0].firstChild.checked){
    		if(text!=''){
    			text = text+','+tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
    		}else{
    			text = tab.rows[j].cells[3].getElementsByTagName("a")[0].innerHTML;
    		}
    		count++;
    	}
      
      }
	  if(text==''){
		  alert('please select some assets to kickoff');
	  }
	  
	  if(count>10){
		  alert('can not do provision test on more than 10 assets');
	  }
	  
	  $.ajax({
          type:"POST",
          url :"/reparo/tools/bulkprovisiontest?output=json",
          data: JSON.stringify({'assetIDs':text}),
          contentType: 'application/json',
          beforeSend:function(){
             
          },
          success:function(data){
        	  if(data.status.statusCode == 200) {
                var entityList = data.result.result;
                var arrayLength = entityList.length;
                for (var i = 0; i < arrayLength; i++) {
                	
                	var table = document.getElementById('jobTable');
                	var row = table.insertRow(1);
                	var cell1 = row.insertCell(0);
                	var cell2 = row.insertCell(1);
                	var cell3 = row.insertCell(2);
                	cell1.innerHTML = entityList[i]['_name'];
                	cell2.innerHTML = entityList[i]['jobid'];
                	cell3.innerHTML = "<div id='sDiv_"+entityList[i]['_name']+"'>kicked off</div>"
                	window.setInterval(function(asset, jobid) {        		  
              		  $.get(jobid+"?output=json", function(data){
              			  if(typeof data.result === 'undefined' || typeof data.result === null || typeof data.result.result[0] === 'undefined' || typeof data.result.result[0] === null){
              				result = data.status.status;  
              			  }else{
              				result = data.result.result[0].executionStatus+'';  
              			  }
              			  
              			  $("#sDiv_"+asset).html(result);        			 
              		  });             		    
             		  }, 5000, entityList[i]['_name'], entityList[i]['jobid']);
                }
                if(document.getElementById("jobTable").rows.length>1){
                	document.getElementById("jobTable").style.display = "none";
                }else{
                	document.getElementById("jobTable").style.display = "none";
                }
              }else{
              	alert('provision test kickoff failed');              	
              }
        	  
        	  
        	  
        	  
          },
          complete: function(XMLHttpRequest, textStatus){
              
          },
          error: function(){
              
          }
       });
	}

    
    
    function selectCandidates() {  
      var selectNumber = document.getElementById('totalNumber').value;
      var totalNumber = 0;
      var cbs = document.getElementsByTagName('input');
   	  for(var i=0; i < cbs.length; i++) {
   	    if(cbs[i].type == 'checkbox' && cbs[i].id.startsWith('cb_')) {
   	    	totalNumber++;
 	      cbs[i].checked=false;
   	    }
   	  }
   	  if(selectNumber>totalNumber){
   		selectNumber = totalNumber;
   	  }
   	  var maxPerRack = document.getElementById('maxPerRack').value;
   	  var map = {};
   	  
   	  for(var i=0; i < cbs.length; i++) {
   	    if(cbs[i].type == 'checkbox' && cbs[i].id.startsWith('cb_') && selectNumber>0) {
   	      var assetId = cbs[i].id.substring(3);
   	      var rackId = document.getElementById('rackid_'+assetId).innerText;
   	      if(!(rackId in map)){   	    	  
   	    	  map[rackId] = 1;
   	    	  cbs[i].checked=true;
   	    	  cbs[i].parentNode.parentNode.parentNode.insertBefore(cbs[i].parentNode.parentNode,cbs[i].parentNode.parentNode.parentNode.rows[1]);
	 	      selectNumber--;	 	      
   	      }else{
   	    	  if(map[rackId]<maxPerRack){
   	    		  map[rackId] = map[rackId]+1;
   	    		  cbs[i].checked=true;
   	 	          selectNumber--;
   	    	  }else{
   	    		 continue; 
   	    	  }
   	    	
   	      }
 	      
   	    }
   	  }
   	  
   	  
   	  
  	}
    
    //$("#sTable").tablesorter();    
    $("#sTable").tablesorter({sortList: [[2,0]]});
    function buildfilterContent() {
    	var filter = "";
    	
    	var re = /[\s,;]+/;
    	var targets = $('#targets').val().split(re);    	
    	var racks = '';
    	var assets = '';    	
    	for(var i=0; i < targets.length; i++) {    		
    		var t = targets[i];    		
    		if(t.toLowerCase().startsWith('asset')){
    			assets = assets + t +";";	
    		}else if(t!=""){
    			t = t.replace(new RegExp(':', 'g'),'__');
    			racks = racks + t +";";
    		}    		
    	}
    	    	
   		var value = $('#selector-rackid option:selected').val();
   		if(value!="all"){
   			value = value.replace(new RegExp(':', 'g'),'__');
   			racks = racks+value+";";
   		}
   		//$('#selector-rackid option[value="all"]').attr("selected", "selected");
   		$('#selector-rackid').val("all").change();
   	
    	
    	var sel = $('select').filter(function(){
    		if(this.id.startsWith('selector-') && this[this.selectedIndex].value!='all'){    			
    			return true;
    		}else{
    			return false;
    		}
    	}).get();
    	
    	for(var i=0; i < sel.length; i++) {
    		var name = sel[i].name;
    		var value = "";
    		var op = "=";
    		if (name == "sku"){
    			for(var j=0; j<sel[i].selectedOptions.length; j++) {
    				if(j==(sel[i].selectedOptions.length-1)){
    					value += sel[i].selectedOptions[j].value
    				}else{
    					value += (sel[i].selectedOptions[j].value+";")
    				}
    			}
    			op = "@";
    		}else{
    			value = sel[i][sel[i].selectedIndex].value;
    		}
    		
    		if (name == "rackid"){
      			value = value.replace(new RegExp(':', 'g'),'__');
      	  	}
    		
   	     	if(i == 0){
   	    		filter=name+":"+op+value;
   	        }else{
   	    		filter+=(","+name+":"+op+value);  
   	        }        	  
		}    
    	
    	if (assets != ""){
    		if (filter != ""){
    			filter+=(",assetid:@"+assets);	
    		}else{
    			filter+=("assetid:@"+assets);
    		}    		
    	}
    	
    	if (racks != ""){
    		if (filter != ""){
    			filter+=(",rackid:@"+racks);	
    		}else{
    			filter+=("rackid:@"+racks);
    		}    		
    	}
    	
    	window.location.href = "/reparo/search/assets/warmcache?filter="+filter;    	
    	
    }
    
</script>
<%
/*
Map allocatedMap = CacheManager.getInstance().getMap("snow.allocatedmap");
if(allocatedMap==null){
	allocatedMap = new HashMap();	
}*/

ArrayList<String> rackIdList=new ArrayList<String>();
ArrayList<String> cosList=new ArrayList<String>();
ArrayList<String> rrList=new ArrayList<String>();
ArrayList<String> computeTypeList=new ArrayList<String>();
SearchIndex sindex = (SearchIndex) IndexManager.getInstance().getIndex("", IndexManager.TYPEAHEAD_INDEX);            
if (sindex != null && sindex.getList() != null) {
	for (Entity entity : sindex.getList()) {
		if (IndexManager.RACK.equals(entity.getType())) {
			rackIdList.add(entity.get(StateConstants.RACKID));
		}else if(IndexManager.ASSET.equals(entity.getType())){
			String cos = entity.get(StateConstants.CLASS_OF_SERVICE);
			if(!cosList.contains(cos)){
				cosList.add(cos);
			}			
			String rr = entity.get(StateConstants.RESERVED_RESOURCE);
			if(!rrList.contains(rr)){
				rrList.add(rr);
			}
			String ct = entity.get(StateConstants.COMPUTETYPE);
			if(!computeTypeList.contains(ct)){
				computeTypeList.add(ct);
			}			
		}
	}
}
Collections.sort(rackIdList);


EntityResponse it = (EntityResponse)pageContext.findAttribute("it");
EntityResult result = (it == null ? null : (it.getResult() == null || it.getResult().getResult() == null || it.getResult().getTotalNum() == 0) ? null : it.getResult());

/*
try{
	if(result!=null && result.getTotalNum()<=100){
		List<String> assetIDs = new ArrayList<String>();
		for (Entity search : result.getResult()) {    	
	        String assetid = search.get(StateConstants.ASSETID);
	        assetIDs.add(assetid);
		}
		List<Entity> entities = SnowClient.getService().queryWCStateByIds(assetIDs);
		if(entities!=null && entities.size()>0) {
			for(Entity e: entities) {
				String state = e.get("x_ebay_dc_asset_u_capacity_state");
				String assetid = e.get("assetId");
				if(StringUtils.equalsIgnoreCase(state, "Allocated")) {
					allocatedMap.put(assetid, Boolean.TRUE);
				}else{
					allocatedMap.remove(assetid);
				}
			}
		}
	}
}catch(Exception ignore){}
*/

String skuFilterValue= null;
String rackidFilterValue= "";
String assetidFilterValue= "";
String datacenterFilterValue= null;
String regionFilterValue= null;
String healthstatusFilterValue= null;
String classOfServiceFilterValue= null;
String reservedResourceFilterValue= null;
String computetypeFilterValue= null;
String verifiedDaysFilterValue= null;
String rnpciFilterValue= null;
String checkDateFilterValue= null;
 
if(it!=null){
	String filterString = it.getFilter();
	String[] filters = new String[]{};
	if(filterString!=null && filterString.length()>0 && !filterString.equalsIgnoreCase("none")){
		filters = filterString.split(",");
	}
	for (String filter: filters){
		String key = filter.substring(0, filter.indexOf(":"));
		if(key.equalsIgnoreCase("sku")){
			skuFilterValue=filter.substring(filter.indexOf(":@")+2).trim();
		}else if(key.equalsIgnoreCase("datacenter")){
			datacenterFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("region")){
			regionFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("healthstatus")){
			healthstatusFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("classOfService")){
			classOfServiceFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("reservedResource")){
			reservedResourceFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("computetype")){
			computetypeFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("verifieddays")){
			verifiedDaysFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("rnpci")){
			rnpciFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("checkdate")){
			checkDateFilterValue=filter.substring(filter.indexOf(":=")+2).trim();
		}else if(key.equalsIgnoreCase("rackid")){
			if(filter.indexOf(":=")>0){
				rackidFilterValue=filter.substring(filter.indexOf(":=")+2).trim();	
			}else if(filter.indexOf(":@")>0){
				rackidFilterValue=filter.substring(filter.indexOf(":@")+2).trim();	
			}			
			if(rackidFilterValue.indexOf("__")>-1){
				rackidFilterValue=rackidFilterValue.replaceAll("__", ":");
			}
		}else if(key.equalsIgnoreCase("assetid")){
			assetidFilterValue=filter.substring(filter.indexOf(":@")+2).trim();			
		}
	}
}
%>


<div class="resultdata">
    <div class="span11" style="margin:4px">
        <div class="box-header" style="background:#EFEFEF">
            <i class="icon-wrench"></i>Warm Cache Health Check
        </div>    
        <div class="box-table"><div class="content-inner">        
        
        <table border=0 cellpadding=2 cellspacing=2 width="100%">
        
        

    <tr id="search0"><td colspan="8">Please select warm cache assets with following filters:
        <hr/></td></tr>
    <tr id="search1" valign=top><td><b>SKU&nbsp;</b></td><td width="30%">
    <select id="selector-sku" name="sku" style="width:300px">
		<%
		HashMap biosVersionMap = new HashMap(); 
		SKUHelper helper = new SKUHelper();
		List<Entity> entities = helper.getAllSkuList();	
	    for (Entity sku : entities) {	    	
	    	try{
	    		if(sku!=null && sku.get(StateConstants.BIOS_VERSIONS)!=null){
	    		String version = JSONObject.fromObject(sku.get(StateConstants.BIOS_VERSIONS)).get("latestversion").toString();
	    		biosVersionMap.put(sku.getName(), version);
		%>
				<option 
				value="<%=StringUtils.defaultString(sku.getName())%>" <%if(skuFilterValue!=null && skuFilterValue.toLowerCase().indexOf(sku.getName().toLowerCase())>-1){%>selected<%}%>><%=StringUtils.defaultString(sku.getName())%></option>
		
			<%
	    		}
	    	}catch(Exception ignore){}
	    }%>
		<option value="all" <%if(skuFilterValue==null){%>selected<%}%>>All</option>
		
	</select> </td> 
	<td nowrap><b>Rack ID&nbsp;</b></td> <td width="30%">
    <select id="selector-rackid" name="rackid">
		<%				
        for (String key : rackIdList) {       			
        %>
			<option value="<%=key%>"><%=key%></option>
		
		<%} %>
		<option value="all" selected>All</option>
		
	</select> </td>  
	<td width="10%" nowrap><b>Check Date</b></td><td width="20%">
        <select id="selector-checkdate" name="checkdate" style="width:120px">
		<option value="3" <%if(checkDateFilterValue!=null&&checkDateFilterValue.equalsIgnoreCase("3")){%>selected<%}%>>In 3 days</option>
		<option value="10" <%if(checkDateFilterValue!=null&&checkDateFilterValue.equalsIgnoreCase("10")){%>selected<%}%>>In 10 days</option>
		<option value="all" <%if(checkDateFilterValue==null){%>selected<%}%>>All</option>
		</select> </td> 
	<!--<td><b>COS&nbsp;</b></td><td width="20%">
        
        <select id="selector-cos" name="classOfService" style="width:120px">
		<%				
        for (String key : cosList) {       			
        %>
			<option value="<%=key%>" <%if(classOfServiceFilterValue!=null&&classOfServiceFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(classOfServiceFilterValue==null){%>selected<%}%>>All</option>
		
		</select> </td>--> 
		<!-- <td><b>Region&nbsp;</b></td><td width="20%">
        
        <select id="selector-region" name="region" style="width:100px">
		<option value="phx01" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("phx01")){%>selected<%}%>>phx01</option>
		<option value="phx02" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("phx02")){%>selected<%}%>>phx02</option>
		<option value="slc01" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("slc01")){%>selected<%}%>>slc01</option>
		<option value="slc02" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("slc02")){%>selected<%}%>>slc02</option>
		<option value="slc03" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("slc03")){%>selected<%}%>>slc03</option>		
		<option value="mcc10" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("mcc10")){%>selected<%}%>>mcc10</option>
		<option value="lvs01" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("lvs01")){%>selected<%}%>>lvs01</option>
		<option value="lvs02" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("lvs02")){%>selected<%}%>>lvs02</option>
		<option value="lvs03" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("lvs03")){%>selected<%}%>>lvs03</option>
		<option value="lvs04" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("lvs04")){%>selected<%}%>>lvs04</option>		
		<option value="chd01" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("chd01")){%>selected<%}%>>chd01</option>
		<option value="chd02" <%if(regionFilterValue!=null&&regionFilterValue.equalsIgnoreCase("chd02")){%>selected<%}%>>chd02</option>
		<option value="all" <%if(regionFilterValue==null){%>selected<%}%>>All</option>
		
		
		</select> </td> -->
		<!--
		<td><b>HealthStatus&nbsp;</b></td><td width="20%">        
        <select id="selector-healthstatus" name="healthstatus" style="width:150px">
		<option value="healthy" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("healthy")){%>selected<%}%>>Healthy</option>
		<option value="maintenance" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("maintenance")){%>selected<%}%>>Maintenance</option>
		<option value="seedetail" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("seedetail")){%>selected<%}%>>SeeDetail</option>
		<option value="onprobation" <%if(healthstatusFilterValue!=null&&healthstatusFilterValue.equalsIgnoreCase("onprobation")){%>selected<%}%>>OnProbation</option>		
		<option value="all" <%if(healthstatusFilterValue==null){%>selected<%}%>>All</option>
		</select> </td> -->
    </tr>
    
    
    <tr id="search2" valign=top><td><b>RR</b></td><td width="30%">
        
        <select id="selector-reservedresource" name="reservedResource" style="width:250px">
		<%				
        for (String key : rrList) {       			
        %>
			<option value="<%=key%>" <%if(reservedResourceFilterValue!=null&&reservedResourceFilterValue.equalsIgnoreCase(key)){%>selected<%}%>><%=key%></option>
		
		<%} %>
		<option value="all" <%if(reservedResourceFilterValue==null){%>selected<%}%>>All</option>
		
		</select> </td>   
		 
		<!-- <td><b>Verified In</b></td><td width="20%">
        <select id="selector-verifieddays" name="verifieddays" style="width:100px">
		<option value="3" <%if(verifiedDaysFilterValue!=null&&verifiedDaysFilterValue.equalsIgnoreCase("3")){%>selected<%}%>>3 days</option>
		<option value="10" <%if(verifiedDaysFilterValue!=null&&verifiedDaysFilterValue.equalsIgnoreCase("10")){%>selected<%}%>>10 days</option>
		<option value="30" <%if(verifiedDaysFilterValue!=null&&verifiedDaysFilterValue.equalsIgnoreCase("30")){%>selected<%}%>>30 days</option>
		<option value="all" <%if(verifiedDaysFilterValue==null){%>selected<%}%>>Not limited</option>
		</select> </td> --> 
		<!--
		<td><b>RNPCI</b></td><td width="20%">
        <select id="selector-rnpci" name="rnpci" style="width:100px">
		<option value="yes" <%if(rnpciFilterValue!=null&&rnpciFilterValue.equalsIgnoreCase("yes")){%>selected<%}%>>Yes</option>
		<option value="no" <%if(rnpciFilterValue!=null&&rnpciFilterValue.equalsIgnoreCase("no")){%>selected<%}%>>No</option>
		<option value="all" <%if(rnpciFilterValue==null){%>selected<%}%>>All</option>
		</select> </td> -->
		<td><b>Data Center</b></td><td width="20%">
        <select id="selector-datacenter" name="datacenter" style="width:100px">
		<option value="LVS" <%if(datacenterFilterValue!=null&&datacenterFilterValue.equalsIgnoreCase("LVS")){%>selected<%}%>>LVS</option>
		<option value="SLC" <%if(datacenterFilterValue!=null&&datacenterFilterValue.equalsIgnoreCase("SLC")){%>selected<%}%>>SLC</option>
		<option value="RNO" <%if(datacenterFilterValue!=null&&datacenterFilterValue.equalsIgnoreCase("RNO")){%>selected<%}%>>RNO</option>
		<option value="all" <%if(datacenterFilterValue==null){%>selected<%}%>>All</option>
		</select> </td> 
		
		   	
    </tr>
    <tr id="search3" >    
    	<td  align="left" colspan="8"><hr/><textarea name="targets" id="targets" rows="10" placeholder="ASSETID, RACKID (split with ';' or ',' or space). e.g. ASSET00756490, ASSET00756491, ..." style="width: 1000px;"><%=rackidFilterValue+assetidFilterValue%></textarea></td>            
    </tr>
    <tr id="search3" >    
    	<td  align="right" colspan="8"><hr/><input class="btn btn-primary" type="button" onclick="buildfilterContent();" value="Search"></td>            
    </tr>
    
    </table>
        
       
        </div></div>
        
        <%        
        if (it!=null && result != null && it.getFilter()==null) {
			int status = it.getStatus().getStatusCode();
			if(status == 200){
		%>
			<br>
			<h4> Output:</h4>
			<table border=1 cellpadding=2>
			<tr><th> Asset/Fqdn </th> <th> Job ID </th></tr>
				<% for (Entity job : result.getResult()) {  %>					
					<tr><td><%=job.getName()%></td>
					<%String jobid = job.get("jobid");
						String urlPattern = "^(http:\\/\\/|https:\\/\\/)?[a-z0-9]+([\\-\\.]{1}[a-z0-9]+)*\\.[a-z]{2,5}(:[0-9]{1,5})?(\\/.*)?$";
						Boolean isUrl = jobid.matches(urlPattern);
					if(isUrl){ %>
						<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td>
					<%}else{%>
						<td><%=job.get("jobid")%></td>
					<%}%>

					<!--<%if(job.get("jobid")!=null && job.get("jobid").toLowerCase().contains("set health value to")){ %>
						<td><%=job.get("jobid")%></td>
					<%}else{%>
						<td> <a href="<%=StringUtils.replace(job.get("jobid"), "|", "%7C")%>"><%=job.get("jobid")%></a></td>
					<%}%>-->
					</tr>
				<% } %>
			</table>
			<%	} %>
		<%	} %>

<% if(it!=null && it.getFilter()!=null) {%>
	<script type='text/javascript'>
		$('#query').attr('checked', true).triggerHandler('click');	
	</script>
<%}else{%>
	<script type='text/javascript'>
		$('#assetinput').attr('checked', true).triggerHandler('click');
	</script>
<%} %>
<script>
	$('#jobname').on('change', function () {
		if (this.value == 'flipstatushv') {
	    	$("#flipstatusconditional").show();
		} else {
	    	$("#flipstatusconditional").hide();
		}
	});
	
	$('#jobname').on('change', function () {
		if (this.value == 'disablec3hv') {
		    $("#selectconditional").show();
		} else {
		    $("#selectconditional").hide();
		}
		});
	
	var conditionalContent = $('#conditional'),
	group = $('input[type=radio][name=offboard]');
	group.change(function() {
		conditionalContent.toggle(group.filter(':checked').val() === 'dont offboard');
	}).change();

	
	function switchAll(check) { 	
		var cbs = document.getElementsByTagName('input');
		for(var i=0; i < cbs.length; i++) {
			if(cbs[i].type == 'checkbox' && cbs[i].id.startsWith('cb_') && cbs[i].disabled == false) {
				cbs[i].checked=check;
			}
		}
	}
</script>

<%if(it!=null && it.getFilter()!=null && result!=null){ %>
<hr>
	<div style='overflow:auto; <%if(it.getResult().getTotalNum()>50){%>height:500px;<%}%>'>
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed">
		<thead>		
			<tr>		    
			    <td colspan="10">	    
			        Filter is <b>"<%=it.getFilter().replaceAll("__",":")%>"</b>.&nbsp;&nbsp;    
			    <b><%=result.getTotalNum()%></b> warm cache assets returned.
			    </td>		    
		    </tr>		    	    
		    <tr>
		    	<th><input type="checkbox" style="vertical-align:top" onchange="switchAll(this.checked);"></th>
		    	<th>SKU</th>
		    	<th>Rack</th>
		    	<th>Asset</th>
		    	<!-- <th>COS</th> -->
		        <th>RR</th>
		        <th>Status</th>
		        <!--<th>RNPCI</th>-->
		        <th>Check Date</th>
		        <th>Job Status <img src="/img/<%=PaasContext.getBuildId()%>/refresh.png" onclick="location.reload();"/></th>
		        <th>Ticket</th>
		        <th>Allocated</th>
		    </tr>
	    </thead>
	        
	    <tbody>
	      
	    <%	   
	    	
	    	for (Entity search : result.getResult()) {
	    	boolean running = StringUtils.containsIgnoreCase(search.get(StateConstants.JOB_STATUS),"executing");
	        String status = StringUtils.defaultString(search.get(StateConstants.HEALTHSTATUS));
	        String color = "black";
	        if(StringUtils.equalsIgnoreCase(status, "healthy")){
	        	color = "green";
	        }else if(StringUtils.equalsIgnoreCase(status, "maintenance") || StringUtils.equalsIgnoreCase(status, "failed")){
	        	color = "red";
	        }
	        pageContext.setAttribute("entity", search);
	    %>
	        <tr valign=top >
		        <td><input id="cb_<%=search.get(StateConstants.ASSETID)%>"  value="<%=search.get(StateConstants.ASSETID)%>" type="checkbox" style="vertical-align:top" <%=running?"disabled":""%>></td>
		        <td nowrap><%=search.get(StateConstants.SKU)%></td>
		        <td nowrap><a id="rackid_<%=search.get(StateConstants.ASSETID)%>" href="/reparo/racks/<%=search.get(StateConstants.RACKID)%>"><%=search.get(StateConstants.RACKID)%></a>
		        <td nowrap>
		        <a href="/reparo/assets/<%=search.get(StateConstants.RACKID)%>/<%=search.get(StateConstants.ASSETID)%>"><%=search.getName()%></a>	        
		        </td>
		        <!-- <td><%=search.get(StateConstants.CLASS_OF_SERVICE)%></td> -->
		        <td><%=StringUtils.defaultString(search.get(StateConstants.RESERVED_RESOURCE))%></td>
		        <td id="JH_<%=search.get(StateConstants.ASSETID)%>"><font color='<%=color%>'><%=status%></font></td>        	        
		        <!--<td><%=StringUtils.defaultString(StringUtils.isBlank(search.get(StateConstants.RNPCI))?"All":search.get(StateConstants.RNPCI))%></td>-->
		        <td id="JD_<%=search.get(StateConstants.ASSETID)%>"><%=search.contains(StateConstants.JOB_DATE)?search.get(StateConstants.JOB_DATE):""%></td>        	        
		        <td id="JS_<%=search.get(StateConstants.ASSETID)%>"><a href="/reparo/jobs/details/<%=search.get(StateConstants.JOB_ID)%>"><%=search.contains(StateConstants.JOB_STATUS)?search.get(StateConstants.JOB_STATUS):""%></a></td>
		        <td><a href="<%=PaasContext.getProperty("snow.portal.uri") + search.get(StateConstants.JOB_TICKET)%>"><%=search.contains(StateConstants.JOB_TICKET)?search.get(StateConstants.JOB_TICKET):""%></a></td>
		        <td id="AL_<%=search.get(StateConstants.ASSETID)%>"><%=search.contains(StateConstants.SNOW_ALLOCATED)?search.get(StateConstants.SNOW_ALLOCATED):""%></td>        	        
		        
	        </tr>
	    <%}%>
	</tbody></table>
	</div>
	<!-- 
	<br/>
	Total Number <input style="width:100px;margin:0;" id="totalNumber" type="text" name="totalNumber" style="width: 50px;"> &nbsp;&nbsp;Max Number Per Rack <input style="width:100px;margin:0;" id="maxPerRack" type="text" name="maxPerRack" style="width: 50px;"> &nbsp;&nbsp;<input type="button" name="select" value="select" onclick="selectCandidates();"/>
	<br/> -->
	<hr>	 
	 <input style="display:none" id="jobname" name="job" type="text" value="createcomputetest">	 
	 <button id="chkbtn" class="btn btn-primary" onclick="if(confirm('Are you sure to do health check on all selected assets?')){kickoffFAJ();}">Health Check</button> &nbsp;&nbsp;&nbsp;&nbsp; <button id="markbtn" class="btn btn-primary" onclick="if(confirm('Are you sure to do mark allocated on all selected assets?')){markAllocated();}">Mark Allocated</button>		
<%}else if(it!=null && it.getFilter()!=null){%>
<hr>
	<table id="sTable" class="tablesorter table table-bordered table-striped table-condensed"><thead>		
	    <tr><td colspan="12">	    
	        Filter is <b>"<%=it.getFilter().replaceAll("__",":")%>"</b>.&nbsp;&nbsp;    
	    <b>0</b> warm cache assets found with this filter.
	    </td></tr>	
	    </thead>
	</table>
<%}%>
<br/><br/>
<table style="display:none" id="jobTable" class="tablesorter table table-bordered table-striped table-condensed">
	<tr><th width="10%">Asset</th><th width="80%">Health Check Job</th><th width="10%"><div id="sDiv">Status</div></th></tr>		
	    
</table>
    </div>
</div>
<script>
$("#sTable").tablesorter({
	sortList: [[7,1]],
	headers: {0: {sorter: false}}
});
</script>
<%@include file="../../apifooter.jsp"%>
