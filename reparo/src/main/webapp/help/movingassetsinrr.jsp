<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Moving Assets in Reserved Resources</h3>
    <ul>
		<li>Get yourself authorized to perform IAAS operations. Refer to the "How" section of the <a href="https://wiki.vip.corp.ebay.com/display/Provisioning/Authorize+IAAS+Usage">Authorize IAAS Usage</a> document.</li>
		<li>Install a REST client, such as RESTClient (a debugger for RESTful web services).</li>
		<li>Open RESTClient in your browser.</li>
		<li>To remove assets from a reserved resource (for example: RR-Eval-QA), create a POST request with URL: https://cmiaas.vip.ebay.com/cloud/services/v1/IaaSService/reservedresource/RR-Eval-QA/action/removeassets</li>
		<li>Create a payload with a list of assets to be removed from the reserved resource. For example:</li>
		<blockquote>
		{
		    "assets": [
		        "ASSET00258038",
		        "ASSET00259483",
		        "ASSET00303401"
		    ]
		}
		</blockquote>
		<li>Generate a IAF token. Goto http://d-shc-clouddev13.corp.ebay.com:8080/dashboard/accesspoints/createCname. You'll need special credentials to log-in. Ask someone in the IAAS or Reparo teams for this information.</li>
		<li>Once you are logged-in, click on "Generate" and enter your CORP username and password. An IAF token should be generated.</li> 
		<li>Copy this IAF token and add a custom header in RESTClient (X-EBAY-SOA-SECURITY-IAFTOKEN) with this value.</li>
		<li>Click "SEND."</li>
		<li>You should get a 200 OK status code. Make sure the Response body has no error messages.</li>
		<li>At this point, the assets should be removed from the reserved resource.</li>
		<br/>
		<li>To add assets to a reserved resource (for example: RR-Global-NonProd), create a POST request with URL: https://cmiaas.vip.ebay.com/cloud/services/v1/IaaSService/reservedresource/RR-Global-NonProd/action/addassets</li>
		<li>Create a payload with a list of assets to be added to the reserved resource. For example:</li>
		<blockquote>
		{
		    "assets": [
		        "ASSET00258038",
		        "ASSET00259483",
		        "ASSET00303401"
		    ]
		}
		</blockquote>
		<li>Make sure that your custom header (X-EBAY-SOA-SECURITY-IAFTOKEN) is still available.</li>
		<li>Click "SEND."</li>
		<li>You should get a 200 OK status code. Make sure the Response body has no error messages.</li>
		<li>At this point, the assets should be added to the reserved resource.</li>	    
	</ul>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>