To get a dependent library in the nexus repo for use across projects/teams use
the following steps.

Upload the artifacts to http://nxrepository.corp.ebay.com/nexus/index.html#welcome
You can also manually upload artifact to repo by using above UI
The username/password are cloudvertical/cloudvertical

OR
mvn deploy:deploy-file -DgroupId=com.ebay.cloud.cms -DartifactId=<artifact_id> -Dversion=<version> -Dpackaging=jar -Dfile=<jar fully qualified path> -DrepositoryId=cloud.releases -Durl=http://nxrepository.corp.ebay.com/nexus/content/repositories/cloud.releases -DpomFile=<pom.xml>

I think you would need to add the username and password in your settings.xml for doing the command line push.

Thanks,
Vijeya

