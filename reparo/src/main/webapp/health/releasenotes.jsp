<%@page import="com.ebay.cloud.reparo.config.PaasContext" %>
<%@page import="com.ebay.cloud.reparo.util.DateUtil" %>
<%@include file="../header.jsp"%>
<div class="container-fluid">
  <%@include file="../notify.jsp"%>
  <h2>Release Notes</h2>
  <div class="row-fluid">
  <h4>02/27/2015</h4>
  	<ul>
	<li>As part of cloning the existing AZ parameters  for new AZ build, automated replacing hostnames, parameter values and AZ-level vip names.</li>
	<li>Implemented script to get the list of hostnames for a given IAAS provision job, that will be used in the new AZ build wrapper.</li>
	<li>Enable near real-time user notification for unreachable VMs due to dead hypervisors and its remediation.</li>
	<li>Prepared a catalog of existing Zabbix triggers and correlated with the alert raised counts.</li>
	<li>Provided support for hadoop robot vip cut-over.</li>
	<li>Bug fixed: No drift data in One dashboard.</li>
  	</ul>
  <h4>01/30/2015</h4>
  	<ul>
	<li>Enabled 2FA for Reparo Prod and Pre-prod.</li>
	<li>Reclamation Shark to reclaim C3 vm's based on telemetry data is complete.</li>
	<li>EEnhanced FaultyESXMigrate to delete C3 vm's with no PAAS.</li>
	<li>Enhanced rack validation job to check for reverse DNS entries in DHCP scopes.</li>
	<li>Integrated Phantom C3 Disable Hypervisor.</li>
	<li>Implementation of P3G3 HP SKU Modeling.</li>
  	</ul>
  <h4>12/05/2014</h4>
  	<ul>
	<li>Updated reparo to use new dhcp scripts which has better error handling.</li>
	<li>Enhanced PXE jobs to do BMC reset in case of pxe/create lom user failures.</li>
	<li>Enabled auto re-register of assets in paypal.</li>
	<li>Added a field to distinguish the apps that are marked by Linnaeus for decom</li>
  	</ul>
  <h4>11/21/2014</h4>
  	<ul>
	<li>Enabled faultyMigrate for C3 hypervisors including calling of Offboarding API</li>
	<li>911-hypervisor rebalancing enabled on production raptor apps; currently working in semi-automated fashion</li>
	<li>App wise filtering enabled in Hypervisor rebalancing; CPU usage resource metrics added to indexing for hypervisor rebalancing report</li>
	<li>Added notification and nuke VM support for C3 VM shark</li>
  	</ul>
  <h4>11/14/2014</h4>
  	<ul>
    <li>Changes to Reclamation shark to ping Altus CI/Staging boxes added along with email notification to the altus DL.</li>
    <li>911-Availabilty Hypervisor Rebalancing execution and testing in progress.</li>
    <li>Faulty C3 ESX migration code changes completed. Waiting on one-time email sync to be run and vm drift to be completed by C3 team.</li>
    <li>Cassini changes to open search tickets for only RR-Cassini and compute type cassini.</li>
  	</ul>
  <h4>11/07/2014</h4>
  	<ul>
    <li>Reclamation shark to ping Altus CI/Staging boxes added along with email notification to the altus DL.</li>
    <li>911-Availabilty Hypervisor Rebalancing backend job code complete with updated changes of CMPAAS API's.</li>
    <li>Added Phantom C3 on demand hypervisor health check on diagnostics page.</li>
    <li>Added SSL certs for Agent communication.</li>
  	</ul>
  <h4>10/31/2014</h4>
  	<ul>
    <li>Reclamation shark to ping Altus CI/Staging boxes added along with UI.</li>
    <li>911-Availabilty Hypervisor Rebalancing UI added.</li>
    <li>911-Availabilty Hypervisor Rebalancing backend job code complete.</li>
    <li>Integrated pager support for the holidays into Lumos.</li>
    <li>Phantom offboard hypervisor job integrated into Reparo.</li>
    <li>Bug fixes in remediation and onboarding.</li>
  	</ul>
  <h4>10/24/2014</h4>
  	<ul>
    <li>C3 off boarding hypervisor option added to asset drop down for Super admins. This will call Phantom off boarding api.</li>
    <li>C3 Hypervisor health report from Phantom has been added to Reparo.</li>
    <li>Added bulk move to SACHECK of all VM's on a hypervisor as requested by SEC.</li>
    <li>Added Zabbix monitors for paypal DCG in Lumos.</li>
    <li>Bug fixes in remediation and onboarding.</li>
  	</ul>
  <h4>10/17/2014</h4>
  	<ul>
    <li>Cassini maintenance boxes reimage functionality enhancements to fit their needs further.</li>
    <li>Implemented a feature to check LOM ping status on Asset page as requested by SEC.</li>
    <li>Added bulk move to SACHECK of all VM's on a hypervisor as requested by SEC.</li>
    <li>Added "assigned group" to tickets index as requested by Elmer.</li>
    <li>Added sleep times in between pxe commands because of DHCP failures in SLC.</li>
    <li>Bug fixes in remediation and onboarding.</li>
  	</ul>
  <h4>10/10/2014</h4>
  	<ul>
    <li>Reclamation shark is released to production. It reclaims all the vm's/application services tagged by linneaus as decommed.</li>
    <li>Cassini maintenance boxes reimage functionality added. HealthyAsset job will call cassini api to find out if the box requires reimage. If yes, we reimage the box.</li>
    <li>Implemented feature to change the Trace Ticket status to "PendingImplementation" in case of HealthyAsset job failures.</li>
    <li>Reboot C3 hypervisors and auto ticket them if they are dead even after reboots.</li>
    <li>Bug fixes in remediation and onboarding.</li>
  	</ul>
  <h4>10/03/2014</h4>
  	<ul>
    <li>Onboarded one more rack in PHX04 paypal DCG. Total now reaches to 4 racks.</li>
    <li>Implemented Custom Ticket Report. Anyone can now filter tickets by type, assignee, creator and much more.</li>
    <li>Code complete for reclamation shark. It reclaims all the vm's tagged by linneaus as decommed. Testing in progress.</li>
    <li>Chained Fixed node lom job in production. Successfully fixed a rack with these kind of problems with one click.</li>
    <li>Added new pages for showing assets in "Error" state. This state will primarily used by IAAS to moves assets with non hardware issues. (https://reparo.stratus.ebay.com/reparo/search/assets/Error).</li>
    <li>Added a new page for VM reclamation shark to show all the vm's that currently can be reclaimed.</li>
    <li>Bug fixes in remediation and onboarding.</li>
  	</ul>
  <h4>9/26/2014</h4>
  	<ul>
    <li>Onboarded 270+ assets in PHX04 paypal DCG.</li>
    <li>Implemented Custom Ticket Report. Anyone can now filter tickets by type, assignee, creator and much more.</li>
    <li>Enabled ResetESX as part of auto remediation. ResetESX will kick in if an asset FaultyMigration fails 3 times continuously.</li>
    <li>Coding in progress for Reclamation shark to decom vm's/application services tagged by Linneaus in CMS.</li>
    <li>Implemented chained Fix Node LOM job. Currently Testing in progress.</li>
    <li>Switched Lombardi to Trace for Rack validation.</li>
    <li>Bug fixes in remediation and onboarding.</li>
  	</ul>
  <h4>9/19/2014</h4>
    <ul>
    <li>Changed Cassini flow to reimage assets with no raid for cassini-r0 profile.</li>
    <li>Implemented Zone editor changes after talking to Igor  (https://reparo.stratus.ebay.com/reparo/zoneeditor/overview)</li>
    <li>Implemented email notification to Reparo and IAAS teams if more than 125 assets get flipped to maintenance in a single day.</li>
    <li>Added number of days a particular raptor app is in decommed state.</li>
    <li>Several bug fixes to Onboarding flow.</li>
    </ul>
  <h4>9/12/2014</h4>
    <ul>
    <li>C3 cap add UI implemented.</li>
    <li>Enhanced Rack validation to validate OpenStratus /22 subnet and validate Rack to Room relationship</li>
    <li>Built UI and tooling for maintaining Zones/Segmentation/VRF policy and VLAN/Subnet mappings for data centers (PayPal VRF design).</li>
    <li>Added C3 reliability Report to Lumos which includes % of instances serving traffic.</li>
    <li>Enhanced Rerun job functionality to take user input parameters</li>
    <li>Auto close of tickets (Breakfix, Searchops, JIRA) when a cassini box is moved to Healthy</li>
    <li>Enabled VRF sync functionality.</li>
    <li>App Decom shark enabled to decom all the apps that are in decommed status.</li>
    <li>Added enhanced Faulty Asset filtering for BreakFix team to show Tickets.</li>
    </ul>
  <h4>9/5/2014</h4>
    <ul>
    <li>Implemented Cname alias UI in Reparo tools for adding/removing service aliases.</li>
    <li>Implemented manual capacity add Phantom/C3 functionality</li>
    <li>Built UI and tooling for maintaining Zones/Segmentation/VRF policy and VLAN/Subnet mappings for data centers (PayPal VRF design).</li>
    <li>Enhanced Reparo to support AZ-specific DHCP functionality for PayPal DCG</li>
    <li>Enhanced Reparo to support passing keystone token to UDNS in PayPal DCG</li>
    <li>Added enhanced Faulty Asset filtering</li>
    <li>Enhanced Rack validation to validate OpenStratus /22 subnet and validate Rack to Room relationship</li>
    <li>Added email alert notification any time more than 100 assets are put into maintenance in a single day</li>
    </ul>
  <h4>8/29/2014</h4>
    <ul>
    <li>Enhanced UI to show tool-tip associated with each Asset header toggle.</li>
    <li>Implemented Subnet to VRF sync functionality during on boarding of racks.</li>
    <li>Enabled Reboot of C3 VM’s that are ACTIVE/down for 48+ hours.</li>
    <li>Enabled Sherlock cpu/disk/memory status  for Vms and Baremetals.</li>
    <li>Enabled FixNodeLomShark that runs once a week and analyze and fix all the servers that have LOM and model issues.</li>
    <li>Added ReservedResource information for all the Faulty Assets reports.</li>
    <li>Added ticket type information on Faulty Assets page to distinguish between Breakfix, SearchOps, Jira tickets.</li>
    <li>Add UI for Phantom "C3 Capacity" status into Reparo.</li>
    <li>Added link to system metrics from agent on service instance and node server pages.</li>
    </ul>
  <h4>8/22/2014</h4>
    <ul>
    <li>PayPal asset discovery being pushed nightly to Reparo and now visible in production (marketplace) reparo via toggle in upper-right corner.</li>
    <li>Add UI for Phantom "C3 Capacity" status into Reparo.</li>
    <li>Deployed automated reboot functionality C3 BMs that have been down for 48 hours.  Ticket with ILCM ticket if reboot unsuccessful.</li>
    <li>Switch on boarding enhanced with additional fault codes/diagnostics to assist with debugging switch configuration failures.</li>
    </ul>
  <h4>8/15/2014</h4>
    <ul>
    <li>Cron job to cleanup test VMs and Bms created by Reparo for testing.  11 Bms cleaned up and 41 VMs cleaned up.</li>
    <li>Removed Function and V3 ODB legacy queries/objects as all are modeled in Application Services now per Tools Team.</li>
    <li>Bug fix to remove duplicate tickets on auto-ticketing of Cassini assets after job failure.</li>
    <li>Added C3 Zabbix monitors for PHX and LVS.  Awaiting SLC Zabbix upgrade to add that monitor.</li>
    <li>Enhanced Lumos VIP monitoring with retries prior to alarming.</li>
    <li>PayPal PHX04 indexing enabled and pushing to Production.</li>
    <li>Document PayPal deploy steps for team to follow for new builds.</li>
    <li>SSHManager reworked to fix thread build-up due to ESX ssh login failures (Future timeouts added for all calls)</li>
    </ul>
  <h4>8/8/2014</h4>
    <ul>
    <li>Rack validation enhancements to identify ongoing sync and netdb issues</li>
    <li>Auto-connect IAAS reimage failure tickets to outstanding Cassini Breakfix tickets for tracking</li>
    <li>Added PayPal index sync support and filtering by eBay Marketplaces or PayPal in Reparo.</li>
    <li>Upgraded jClouds library to 1.7.3 to allow exposing additional OpenStack features</li>
    <li>Enabled search by job key. Toggling to jobs affecting a rack or asset is now speedy</li>
    <li>Added new M2 hardware profile for Cassini refurb gear.</li>
    </ul>
  <h4>8/1/2014</h4>
    <ul>
    <li>Enhanced Rack validation and onboarding to support PayPal bonded-switch design</li>
    <li>Added port and vlan sync code for CMS to handle dropped sync activity from netdb sync tools</li>
    <li>Added force NetDB sync UI for Breakfix team and automated vlan/subnet mixup as part of Fix LOM</li>
    <li>Integrated Lumos with C3/Zabbix APIs for Control Plane and Data plane monitoring.</li>
    <li>Enhanced Activity search to support quoted strings and "and" terms instead of "or" terms</li>
    </ul>
  <h4>7/24/2014</h4>
    <ul>
    <li>Setup PayPal Reparo index including indexing of RR-PayPal and RR-PayPal-Cloud assets</li>
    <li>CMS update retry code to deal with master/slave read inconsistency seen in production</li>
    <li>Delete compute UI changed to require reason and email notification added to those with escalation</li>
    <li>Bulk restart of VMs added to Asset UI</li>
    <li>Portus/Docker auto-reclamation of dev instances implemented and enabled</li>
    <li>NetDB sync to CMS triggers added to UI and automated in rack validation</li>
    <li>Enhanced Rack validation to identify switch issues in PayPal DCG and provide UI feedback</li>
    <li>Enhanced Rack page to show Network and Port details for debugging PayPal DCG setup</li>
    <li>Added p2pg3 rack profiles and tested PayPal DCG and provided feedback to Networking on issues</li>
    </ul>
  <h4>7/18/2014</h4>
    <ul>
    <li>Demo Docker containers integrated with eBay (RAS/IP, App Service provisioning, 
    Tech Refresh, Private Registry, Disk Limits)</li>
    <li>Cleaned up jobs DB to prune older jobs automatically</li>
    <li>PayPal PHX03 Reparo instance deployed.  Working through network firewall dependencies.</li>
    <li>Added bd3g3 and bd3g3-2s rack profiles</li>
    </ul>
  <h4>7/11/2014</h4>
    <ul>
    <li>Provided Cassini with reimage support after Breakfix of an asset.</li>
    <li>Jobs scheduler pruning fixed; reparo performance significantly enhanced</li>
    <li>Scheduler enhanced with job key that will allow much faster search for jobs associated with a rack/asset/app/instance.</li>
    <li>Implemented Force LB delete for all flex down and VM nuke jobs (IAAS and PAAS calls)</li>
    <li>Switched to Asset.allocatedCache from AssetServer.reservedResource in state server queries.</li>
    <li>Implemented edit of ServerSKU in sku editor to assist with on boarding new gear.</li>
    <li>Reworked ticketing so ticket types individually indexed allowing multiple SASRV to be opened on a give asset (one for search ops, one for break fix.)</li>
    </ul>
  <h4>6/27/2014</h4>
    <ul>
    <li>Reworked onboarding code for Sanmina SKU changes</li>
    <li>Added support for P2MG3 SKU</li>
    <li>Implemented bulk tool for reset ESX server (for clearing up cassini racks)</li>
    <li>Changed Rack Profile configuration to be property file driven so future SKUs should not need code changes</li>
    <li>Consolidated Delete and Force Delete into a single customer endpoint with logic implemented in Reparo as to which to use</li>
    <li>Removed support for deleting Cassini and Voyager computes (only reimage is available in reparo, Search Ops responsible for any delete needs).</li>
    <li>Implemented blacklist capability for application monitoring</li>
    <li>Reworked PXE boot to improve messaging and SKU validation process</li>
    </ul>
  <h4>6/20/2014</h4>
    <ul>
    <li>Onboarded new Sanmina SKU for Hadoop cluster</li>
    <li>Added new tool to bulk reregister assets</li>
    <li>Built out new paypal configuration for indexing RR-PayPal racks and assets in preparation for DR buildout</li>
    <li>Increased nightly SASRV ticketing to 75 and break fix jobs to 250 to catch up with backlog</li>
    <li>All SASRV tickets opened using the requester login when manually done</li>
    <li>Modified manual SASRV to allow user to associate with a parent ticket</li>
    <li>Enhanced SKU comparison on rack validation to identify closest SKU and diagnose misconfiguration</li>
    </ul>
  <h4>6/13/2014</h4>
    <ul>
    <li>Updated Lumos for public access to Service Monitors</li>
    <li>Retry support for LOM credentials creation to fix numerous prod issues with provisioning</li>
    <li>Added rack profile and BMC/IPMI support for Newisys/Sanmina</li>
    <li>Added feature for generating SKU from facts.yaml</li>
    <li>Added Reserved Resource filtering for all Job activity</li></li>
    <li>Added Force delete node server capability for Breakfix team</li>
    <li>Added support for BD2G3 rack profile</li>
    </ul>
  <h4>6/6/2014</h4>
    <ul>
    <li>Released Lumos to production</li>
    <li>Added Reparo health checks for dhcp, installsvc, netdb and other dependent systems and documented in run book</li>
    <li>Integrated automatic network config with Trace workflow</li>
    <li>Implemented interfaces/switch/vlan/port diff took to compare CMS with NetDB</li>
    <li>Increased nightly jobs and ticketing significantly to catch up with backlog</li>
    <li>Enhanced diagnostics/breakfix automation of missing LOM servers to handle issue with M2 gear and sync</li>
    </ul>
  <h4>5/30/2014</h4>
    <ul>
    <li>Rack validation enhancements for BreakFix (PXE/fault details etc.)</li>
    <li>Added WebTier testing to Lumos for additional app layer validation</li>
    <li>Added Cassini Monitor and Account Group views to Lumos (application monitoring)</li>
    <li>Moved Usage Reports to top with separate jump page for better visibility</li>
    </ul>
  <h4>5/23/2014</h4>
    <ul>
    <li>Added SKU support for P1G3</li>
    <li>Reworked IPMI commands to fix bottlenecks when bringing up new racks</li>
    <li>Modified master index to build 4 times a day: 8:30am, 12:30pm, 4pm, 8pm</li>
    <li>Rack validation reworked as job (rather than UI which was timing out)</li>
    </ul>
  <h4>5/16/2014</h4>
    <ul>
    <li>New MySQL Db setup for Reparo as older Newton DB being dropped</li>
    <li>Application monitoring support added for non-LB based apps (Cassini/Hadooop) and utilized in Lumos</li>
    <li>Added APIs for Linneaus to pull metrics from Reparo for dashboards</li>
    </ul>
  <h4>5/9/2014</h4>
    <ul>
    <li>Purged all state hub code from Reparo</li>
    <li>Cleaned up most dual-path UI and API code for CMS vs. Reparo mappings</li>
    <li>Disabled legacy network config service (used ODB).  Awaiting Trace lombardi endpoint change.</li>
    <li>Changed to use IAAS for all changes to reserved resources</li>
    </ul>
  <h4>5/2/2014</h4>
    <ul>
    <li>Enhanced Register Asset job to discover port and vlan relationships for creating model</li>
    <li>Enabled auto ticketing for Cassini and Voyager boxes if they are down for 5 days</li>
    <li>Added VM capacity usage report</li>
    <li>Enabled support for RR-Global-Secure as if it is RR-Global-Prod</li>
    <li>Added FixNodeLom shark which checks the incomplete model</li>
    </ul>
  <h4>4/25/2014</h4>
    <ul>
    <li>CMS read/write migration completed! (we will continue to dual write to ODB)</li>
    <li>Modified Reparo to flip all boxes down for 5+ days to maintenance and auto-remediate for RR-Global-Prod/NonProd/PaaSQA</li>
    <li>Implemented Rack validation reporting on mfg/error summary (request from Hardware team)</li>
    <li>Enhanced Rack validation with DNS scope and subnet checks</li>
    <li>Changed to use IAAS for all changes to reserved resources</li>
    <li>Enhance Rack onboarding/validation with DNS scope and subnet checks</li>
    <li>Integrated WSM message alerts (code deploys, reboots etc.) into Reparo UI for realtime activity display</li>
    </ul>
  <h4>4/17/2014</h4>
    <ul>
    <li>New Account/Resource/Server/VM/Unprovisioned usage reports utilizing CMS data
    <li>SASRV ticketing and reporting via manufacturer and fault identified (requested from Hardware team)</li>
    <li>Enabled ResetESX to fix faulty ESX servers that IAAS/PAAS can't handle through standard APIs</li>
    <li>Enhanced FaultyMigrate to handle BM servers managed by PaaS</li>
    <li>Label and Component set for all GPS tickets per PaaS L2 request.</li>
    <li>Cassini ticketing customzied to disallow ticketing by Unix ops when taking traffic or not in SACHECK</li>
    <li>Two QATE racks onboarded successfully</li>
    </ul>
  <h4>4/11/2014</h4>
    <ul>
    <li>Added Release Notes to footer in reparo (going back to beginning of year)</li>
    <li>Testing, diff reporting and bug fixes for CMS read</li>
    <li>Added SASRV ticketing features for Hadoop (Application designation)</li>
    <li>Local Ipmitool integration in reparo to reduce load/usage/speed performance of dhcp ssh</li>
    </ul>
  <h4>4/4/2014</h4>
    <ul>
    <li>SASRV ticketing enhanced to include region and reserved resource (per Elmer request)</li>
    <li>Site outage banner notification and stop auto jobs implemented.</li>
    <li>No auto-ticketing of GPS failures if "acceptable" failure (I.e. Trace outage)</li>
    <li>Enhanced CMS diff reports for all objects for data and process validation</li>
    <li>Double the performance of asset, rack validation and diagnostics pages through tuning.</li>
    </ul> 
  <h4>3/28/2014</h4>
    <ul>
    <li>Added Chassis LOM view for Breakfix (per request from Elmer)</li>
    <li>Added VM status and region maps to KVM dashboard/tenants.</li>
    <li>Auto ticketing of GPS failures on faulty migration (in preparation for C3 migration.</li>
    <li>Significantly enhanced the performance of Rack Validation</li>
    <li>Secure racks onboarded for SLC and PHX.</li>
    <li>SKU editor training for Braden Carter</li>
    <li>Enhancements to cases when auto Faulty ESX migration can be kicked off</li>
    <li>Setup tracking of key Reparo activity on https://ewa.vip.eva.ebay.com/ewa/index.php</li>
    </ul>
  <h4>3/21/2014</h4>
    <ul>
    <li>Added support for Secure COS Racks (provisioning, reparo UI, metrics etc.)</li>
    <li>Onboarded LUX rack and assets.  Added support for LUX in UI</li>
    <li>Port network on boarding from on boarding service into reparo and integrate with new Switches UI</li>
    <li>New header for Reparo integrating new Global Header/Store features</li>
    <li>Setup staging server with CMS read (primary) to begin CMS cutover testing</li>
    <li>Modify code (via config) to throw exception on CMS write failure (for CMS primary support)</li>
    <li>Revamped Hadoop breakfix to integrate Hadoop robot APIs and remove manual steps</li>
    </ul>
  <h4>3/14/2014</h4>
    <ul>
    <li>Added Real-Time activity display of jobs in progress (on asset and rack pages)</li>
    <li>Opening Healthy asset ticket on status change for Cassini</li>
    <li>Disallow Delete Compute via Reparo UI for all Cassini and Voyager boxes (per their request).</li>
    <li>Added VM count to servers list for consolidation of hypervisors with low/few Vms.</li>
    <li>Added year-to-date job report extensions</li>
    <li>Network config UI implemented — need networking team to provide APIs for services.</li>
    <li>Added custom OpenStack monitors to Lumos (Nova compute, identity, etc.)</li>
    <li>Implemented Model/Diagnostics shark that goes through every BM each week and validates configuration and networking</li>
    <li>SKU editor read and write, fully implemented.</li>
    </ul>
  <h4>3/7/2014</h4>
    <ul>
    <li>Enhanced sherlock (CPU/Memory/Disk) details for each production compute with pool average metrics.</li>
    <li>Integrated Cassini "blacklist" tickets into reparo (show and don't add additional tickets)</li>
    <li>Disallowed manual opening duplicate SASRV tickets on diagnostics page if a ticket is open.</li>
    <li>Capacity in PHX cleaned up (manual changes to broken RR-OpenStratus of ESX gear).</li>
    <li>Enhanced Nova APIs to jclouds 1.6.3 and add validation to lumos monitoring.</li>
    </ul>
  <h4>2/28/2014</h4>
    <ul>
    <li>Automated NukeVM reclamation via shark.</li>
    <li>JobReport based on messages index (faster and able to report on all jobs for the past year to show failure breakdowns)</li>
    <li>Added subnet validation to rack validation</li>
    <li>Added IP address to all ticketing of messages per Cassini request</li>
    <li>Enhanced instance and asset pages with Sherlock data.</li>
    </ul>
  <h4>2/21/2014</h4>
    <ul>
    <li>Switch and network validation added to rack validate task</li>
    <li>Rack validate and bootstrap integrated with trace automation</li>
    <li>Nuke vm job implemented (manual), for purging faulty vas (extended with flex up for PAAS models).</li>
    </ul>
  <h4>2/14/2014</h4>
    <ul>
    <li>CMS dual-write fully implemented no failures in last 3 days.</li>
    <li>Bulk close tool for ILCM tickets implemented.</li>
    </ul>
  <h4>1/31/2014</h4>
    <ul>
    <li>P1-G3 assets on boarded and being tested via IAAS</li>
    <li>M2 rack successfully onboarded (required manual configuration of L2 switch)</li>
    </ul>
  <h4>1/24/2014</h4>
    <ul>
    <li>Register/Unregister CMS writes fully implemented and being verified.
    <li>Replaced memcached with hazelcast (for opsview design and usage).</li>
    </ul>
  <h4>1/17/2014</h4>
    <ul>
    <li>Reparo messaging and RSS feeds released.</li>
    <li>YAML "validate payload" API and tools interface provided Braden for Eval and vendor-premises gear testing</li>
    <li>Ability to rerun any job implemented.  Important for bootstrap and network jobs that are config intensive</li>
    <li>VMShark has successfully restarted several hundred VMWare Vms for both V3 and Raptor instances.</li>
    </ul>
  <h4>1/10/2014</h4>
    <ul>
    <li>Bug fixes for bootstrapping and register asset (I.e. Fully unregister/reregister)</li>
    <li>Added nova multi-region support</li>
    <li>Enabled C3 visualtion from both nova and ODB</li>
    </ul>
  <h4>1/3/2014</h4>
    <ul>
    <li>Reparo Training video created (on home page)</li>
    <li>Bootstrapping now entirely using reparo (registerAsset pointer in minios moved over)</li>
    <li>New Hadoop (refurb) racks onboarded in 2 days (Breakfix using cleanup utilities)</li>
    </ul>
  </div>
  <%@include file="../footer.jsp"%>
</div>
</body>
</html>
