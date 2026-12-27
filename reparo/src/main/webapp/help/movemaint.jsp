<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@include file="/header.jsp"%>
<div class="container-fluid">
    <h3>Move Asset to Maintenance</h3>
    <p/>
    Here we showcase how to utilize the API to move an asset to Maintenance via
    a remote service call. All assets in maintenance are acted upon by the Reparo
    engine, so this is a common method for tools groups or system administrators
    to initiate remediation on a server.  
    This API corresponds with the "Move to Maintenance" functionality
    available interactivly via the asset cog.
    Documentation for the service API being
    used is at: <a href="<%=PaasContext.getProperty("reparo.uri")%>/reparo/wadl#maintenance">/reparo/wadl#maintenance</a>.
    <br/>
    <h4>Use Authorization Header</h4> 
    All service interfaces require authentication.  You can either use an IAFToken
    set in the request header (<b>X-EBAY-SOA-SECURITY-IAFTOKEN</b>) or pass your
    username:password Base64 encrypted (see
    <a href="<%=PaasContext.getProperty("reparo.uri")%>/console/basicauth.jsp">basicauth</a>)
    <br/>
    <h4>Basic Request</h4> 
    The following request will place the asset in maintenance with a HARDWARE fault:
    <blockquote>
        curl -k -X POST -H "Authorization:Basic ZnJpZW5kbHk6ZnJlZGR5" -d "faultcode=HARDWARE&faultdesc=Raid disk xyz has failed and needs replacement&output=json" "<%=PaasContext.getProperty("reparo.uri")%>/reparo/remediate/maintenance/PHX%3APHX02%3A01%3A01%3A07/ASSET00259243"
    </blockquote>
    In addition to marking the asset in maintenance, you can place the 
    node server in SACHECK:
    <blockquote>
        curl -k -X POST -H "Authorization:Basic ZnJpZW5kbHk6ZnJlZGR5" -d "adminstatus=SACHECK&faultcode=HARDWARE&faultdesc=Raid disk xyz has failed and needs replacement&output=json" "<%=PaasContext.getProperty("reparo.uri")%>/reparo/remediate/maintenance/PHX%3APHX02%3A01%3A01%3A07/ASSET00259243"
    </blockquote>
    The above call places the node server in SACHECK and disables Load Balancer traffic
    to the server (if it is, in fact, behind a load balancer).  It is <i>highly</i> 
    recommended that you set the server in SACHECK so that the BreakFix team is not left
    with the burden of contacting the server owner to schedule downtime.
    <br/><br/>
    If the asset is in a stratus-managed rack, you can use the short hand move to
    maintenance and specify the IP or FQDN of the asset being moved instead of the
    full rack/asset path:
    <blockquote>
        curl -k -X POST -H "Authorization:Basic ZnJpZW5kbHk6ZnJlZGR5" -d "adminstatus=SACHECK&faultcode=HARDWARE&faultdesc=Raid disk xyz has failed and needs replacement&output=json" "<%=PaasContext.getProperty("reparo.uri")%>/reparo/remediate/maintenance/phx02qa03c-fddb.stratus.test.phx.qa.ebay.com"
    </blockquote>
    Upon kicking off a request, the "id" in the JSON response will contain the JOB
    initiated to mark the asset to Maintenance.  This job is largely for logging
    purposes and includes your user credentials so later consumers of this asset
    can see who initiated the action.  This job typically takes less than a minute
    and should not fail so polling for a response is not necessary.
    <br/>
    The <b>faultcode</b> and <b>faultdesc</b> parameters are required.  The <b>faultdesc</b>
    is a free-form string that must provide sufficient details for operations to repair
    the asset.  The <b>faultcode</b> should be one of the following hardware issues:
    DISKFULL, HARDWARE, POWEROFF, LOM, RAID
    <br/>
    <h4>JSON Response</h4> 
    If successful, a JSON response will be returned with a status blocking 
    indicating success (200 statusCode), as well as details about the job initiated
    and asset being acted up.  If the Rack owner is not <i>stratusrack</i> this
    API will perform no action and return a 503 statusCode indicating
    that the request was for a non-stratus mananaged asset and no SASRV tickets will
    be opened.
    <blockquote><pre>
{
  "status": {
    "statusCode": 200,
    "status": "OK",
    "message": "HealthStatus job scheduled to move asset to Maintenance",
    "user": "anonymous",
    "executionMsec": 393,
    "reparoHealthy": true,
    "siteOutage": false,
    "systemTime": 1371852734
  },
  "id": "2013-06-21|HealthStatusJob.68cb829213f0a00020a4f163fffffffe|DEVreparo",
  "parent": "PHX:PHX02:01:01:07",
  "host": "LM-SJN-00714026",
  "label": "ASSET00259243",
  "result": {
    "totalNum": 1,
    "totalScanned": 0,
    "lastModifiedTime": 1371852734,
    "indexTime": 0,
    "result": [
      {
        "_name": "ASSET00259243",
        "_type": "ODB::Asset",
        "_service": "ODB",
        "servertype": "ESX",
        "parenttag": "728313",
        "rootdiskwwn": "wwn-0x600605b003921a1016888af706364887",
        "tag": "728314",
        "raidControllers": {"raidCount":1,"raidController1":{"raidctrl1_cachesize":"512","raidctrl1_device":"LSI MegaRAID SAS 9260-8i","raidctrl1_ld1_raidlevel":"raid10","raidctrl1_ld1_status":"Optimal","raidctrl1_ld_count":"1","raidctrl1_pd_count":"4","raidctrl1_version":"12.12.0-0048"}},
        "allocated": "YES",
        "resourcecapability": {"cos":["QA"]},
        "created": "2012-08-20",
        "updated": "2013-06-21",
        "threads": "24",
        "healthstatus": "Healthy",
        "totaldisk": "597537325056",
        "condition": "None",
        "locationcode": "PHX02-03-150-0108",
        "label": "cloudqeAsset",
        "hwgeneration": "xxx",
        "faultdomain": "PHX02-03-150-0108-1",
        "disks": {"diskCount":1,"disk1":{"disk1_device":"/dev/sda","disk1_firmware":"2.12","disk1_id":"wwn-0x600605b003921a1016888af706364887","disk1_model":"MR9260-8i","disk1_serial":"0087483606f78a8816101a9203b00506","disk1_size":"584843264","disk1_vendor":"LSI"}},
        "bios": {"bios_release_date":"02/16/2011","bios_vendor":"Inventec","bios_version":"1.55.02"},
        "rackid": "PHX:PHX02:01:01:07",
        "manufacturer": "DELL",
        "biostag": "728314",
        "subtype": "Blade",
        "cpucount": "24",
        "model": "XANADU 3.5/6100 2(3.06)X72X4(300)",
        "bmc": {"bmc_ipaddress":"10.109.85.235","bmc_ipsource":"DHCP Address","bmc_macaddress":"00:8c:fa:02:c3:5f","bmc_netmask":"255.255.254.0","bmc_version":"2.21"},
        "adminstatus": "ServingTraffic",
        "state": "Free",
        "mac": "00:8C:FA:02:C3:5F",
        "cores": "12",
        "reservedcapacity": "0",
        "leasedduration": "0",
        "assetstatus": "IN SERVICE",
        "costcenter": "1109099438",
        "rootdiskserialnumber": "0087483606f78a8816101a9203b00506",
        "classOfService": "QA",
        "kernelversion": "2.6.18-194.ESX",
        "disposition": "None",
        "assettype": "Server",
        "usedcapacity": "0",
        "hyperthread": "enabled",
        "site": "eBay",
        "standard": "true",
        "vendor": "Dell USA",
        "bmc_ipaddress": "10.109.85.235",
        "traceratedpower": "210",
        "processors": {"processors":"{\"Intel(R) Xeon(R) CPU           X5675  @ 3.07GHz\":24}","physicalProcessorCount":2,"processorCount":24},
        "memory": "70.77 GB",
        "maxcapacity": "1",
        "group": "MP Site Ops SJ Network",
        "productName": "XS23-TY35",
        "serial": "F5D4ML1.1",
        "ethmac": "008CFA02C35C"
      }
    ]
  }
}
    </pre></blockquote>
    <br/>
    <h4>Already in Maintenance</h4> 
    In the event of a failure, such as the asset already being in Maintenance, the status
    block will indicate an error (500 statusCode) and no job ID will be returned:
    <blockquote><pre>
{
  "status": {
    "statusCode": 500,
    "status": "ERROR",
    "message": "Asset is already in Maintenance",
    "user": "anonymous",
    "executionMsec": 617,
    "reparoHealthy": true,
    "siteOutage": false,
    "systemTime": 1371852838
  },
  "id": "ASSET00259243",
  "parent": "PHX:PHX02:01:01:07",
  "host": "LM-SJN-00714026",
  "label": "ASSET00259243",
  "result": {
    "totalNum": 1,
    "totalScanned": 0,
    "lastModifiedTime": 1371852839,
    "indexTime": 0,
    "result": [
      {
        "_name": "ASSET00259243",
        "_type": "ODB::Asset",
        "_service": "ODB",
        "servertype": "ESX",
        "parenttag": "728313",
        "rootdiskwwn": "wwn-0x600605b003921a1016888af706364887",
        "tag": "728314",
        "raidControllers": {"raidCount":1,"raidController1":{"raidctrl1_cachesize":"512","raidctrl1_device":"LSI MegaRAID SAS 9260-8i","raidctrl1_ld1_raidlevel":"raid10","raidctrl1_ld1_status":"Optimal","raidctrl1_ld_count":"1","raidctrl1_pd_count":"4","raidctrl1_version":"12.12.0-0048"}},
        "allocated": "YES",
        "resourcecapability": {"cos":["QA"]},
        "created": "2012-08-20",
        "updated": "2013-06-21",
        "threads": "24",
        "healthstatus": "Maintenance",
        "totaldisk": "597537325056",
        "condition": "None",
        "locationcode": "PHX02-03-150-0108",
        "label": "cloudqeAsset",
        "hwgeneration": "xxx",
        "health": {"errorCode":99999,"exceptionDesc":"Raid disk xyz has failed and needs replacement","faultCode":"HARDWARE","owner":"anonymous"},
        "faultdomain": "PHX02-03-150-0108-1",
        "disks": {"diskCount":1,"disk1":{"disk1_device":"/dev/sda","disk1_firmware":"2.12","disk1_id":"wwn-0x600605b003921a1016888af706364887","disk1_model":"MR9260-8i","disk1_serial":"0087483606f78a8816101a9203b00506","disk1_size":"584843264","disk1_vendor":"LSI"}},
        "bios": {"bios_release_date":"02/16/2011","bios_vendor":"Inventec","bios_version":"1.55.02"},
        "rackid": "PHX:PHX02:01:01:07",
        "manufacturer": "DELL",
        "biostag": "728314",
        "subtype": "Blade",
        "cpucount": "24",
        "model": "XANADU 3.5/6100 2(3.06)X72X4(300)",
        "bmc": {"bmc_ipaddress":"10.109.85.235","bmc_ipsource":"DHCP Address","bmc_macaddress":"00:8c:fa:02:c3:5f","bmc_netmask":"255.255.254.0","bmc_version":"2.21"},
        "adminstatus": "ServingTraffic",
        "state": "Free",
        "mac": "00:8C:FA:02:C3:5F",
        "cores": "12",
        "reservedcapacity": "0",
        "leasedduration": "0",
        "assetstatus": "IN SERVICE",
        "costcenter": "1109099438",
        "rootdiskserialnumber": "0087483606f78a8816101a9203b00506",
        "classOfService": "QA",
        "kernelversion": "2.6.18-194.ESX",
        "disposition": "None",
        "assettype": "Server",
        "usedcapacity": "0",
        "hyperthread": "enabled",
        "site": "eBay",
        "standard": "true",
        "vendor": "Dell USA",
        "bmc_ipaddress": "10.109.85.235",
        "traceratedpower": "210",
        "processors": {"processors":"{\"Intel(R) Xeon(R) CPU           X5675  @ 3.07GHz\":24}","physicalProcessorCount":2,"processorCount":24},
        "memory": "70.77 GB",
        "maxcapacity": "1",
        "group": "MP Site Ops SJ Network",
        "productName": "XS23-TY35",
        "serial": "F5D4ML1.1",
        "ethmac": "008CFA02C35C"
      }
    ]
  }
}
    </pre></blockquote>
    <h4>Perl Sample</h4> 
    <blockquote><pre>
#!/usr/bin/perl

use LWP::UserAgent;
use Data::Dumper;
use JSON qw( decode_json );

$ENV{HTTPS_VERSION} = 3;
$ENV{PERL_LWP_SSL_VERIFY_HOSTNAME}=0;
my $username = 'reparosubmit_SEtools';
#my $password = encode_base64('ebay@2013');
my $password = 'ebay@2013';

my $location = "PHX:PHX02:01:01:06";
my $asset = "ASSET00259247";
my $hostname = "phx02qa40c-2ccc.stratus.test.phx.qa.ebay.com";

my $faultdesc = "Test hardware fault - tsambar";
my $faultcode = "HARDWARE";
my $data = "faultcode=$faultcode&faultdesc=$hostname $faultdesc&output=json" ;
#my $url = "https://reparo.stratus.ebay.com/reparo/remediate/maintenance/$location/$asset";
my $url = "http://localhost:8080/reparo/remediate/maintenance/$location/$asset";

my $ua = LWP::UserAgent->new(timeout=>10);

my $request = HTTP::Request->new('POST', $url);
   $request->authorization_basic($username, $password);
   $request->content_type('application/x-www-form-urlencoded');
   $request->content($data);

my $response = $ua->request($request);

my $decoded = decode_json($response->content);
print "\nStatus: $decoded->{'status'}{'status'} $decoded->{'status'}{'statusCode'}\n";

print "\nResponse for $url with $data is $response->{_rc}\n";
exit (0);
    </pre></blockquote>
    <%@include file="/footer.jsp"%>
</div>
</body>
</html>
