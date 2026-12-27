LATEST CODE GEN:
    1.0.26
    7/21/2014
    tsambar

CMS generated model code:
    To upgrade, generate-sources from reparo "root" pom.xml:

    mvn -e generate-sources -Dcom.ebay.build.branch=master -Dcom.ebay.build.id=1.0.1 -Dcom.ebay.build.tag=LocalBuild -Dcom.ebay.build.args="-rootDirectory / -deliverable reparo -pooltype prod -calPoolName reparo -dbenv prod -train e000 -enableV3Deploy -buildid 1.0.1" -Dmaven.test.skip=false -Penv-prod

    cp target/cmsmodel/com/ebay/cloud/reparo/cms/cmsmodel/* .
    git add *
    git commit
