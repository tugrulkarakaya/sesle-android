#!/usr/bin/env python3
"""Regenerate the checked-in Xcode project with just Python 3. Run after adding target files."""
from pathlib import Path
import hashlib
import json
import os

os.chdir(Path(__file__).resolve().parents[1])
project = Path('Sesle.xcodeproj')
schemes = project / 'xcshareddata' / 'xcschemes'
schemes.mkdir(parents=True, exist_ok=True)
objects = {}
languages = ['en', 'tr', 'es', 'de', 'fr', 'pt']
names = ['Sesle', 'SesleKeyboard', 'SesleLive']


def ref(name):
    return hashlib.sha256(name.encode()).hexdigest()[:24].upper()


def add(kind, tag, **args):
    key = ref(tag)
    assert key not in objects, tag
    objects[key] = dict(isa=kind, **args)
    return key


def syntax(value, depth=0):
    tab = '\t' * depth
    if isinstance(value, dict):
        return '{\n' + ''.join(f'{tab}\t{key} = {syntax(val,depth+1)};\n'
                               for key, val in value.items()) + tab + '}'
    if isinstance(value, list):
        return '(\n' + ''.join(f'{tab}\t{syntax(val,depth+1)},\n' for val in value) + tab + ')'
    if isinstance(value, str):
        return value if value.isalnum() else json.dumps(value)
    return str(value)


def filespec(path, kind, name=None):
    opts = dict(name=name) if name else {}
    return add('PBXFileReference', 'file:'+path, lastKnownFileType=kind,
               path=path, sourceTree='SOURCE_ROOT', **opts)


def localized(folder, table):
    refs = [filespec(f'{folder}/{code}.lproj/{table}.strings', 'text.plist.strings', code)
            for code in languages]
    return add('PBXVariantGroup', folder+table, children=refs, name=table+'.strings', sourceTree='<group>')


def filetype(filename):
    return {'.swift':'sourcecode.swift', '.entitlements':'text.plist.entitlements',
            '.xcprivacy':'text.xml', '.plist':'text.plist.xml', '.xcassets':'folder.assetcatalog'}[filename.suffix]


files = {}
groups = []
for folder in ['App', 'Keyboard', 'Live', 'Shared', 'UITests']:
    files[folder] = {str(p): filespec(str(p), filetype(p)) for p in sorted(Path(folder).iterdir())
                     if p.suffix in ('.swift','.entitlements','.xcassets','.xcprivacy','.plist')}
    if folder == 'App':
        for table in ['Localizable', 'InfoPlist']:
            files[folder][table+'.strings'] = localized(folder, table)
    if folder == 'Keyboard':
        files[folder]['Keyboard.strings'] = localized(folder, 'Keyboard')
    groups.append(add('PBXGroup', folder, name=folder, sourceTree='<group>', children=list(files[folder].values())))
config = filespec('Config/Project.xcconfig','text.xcconfig')
groups.append(config)

products = {}
for name in names:
    app = name == 'Sesle'
    products[name] = add('PBXFileReference','product:'+name,
        explicitFileType='wrapper.application' if app else 'wrapper.app-extension',
        includeInIndex=0, path=name+('.app' if app else '.appex'), sourceTree='BUILT_PRODUCTS_DIR')
test_name = 'SesleUITests'
products[test_name] = add('PBXFileReference','product:'+test_name,explicitFileType='wrapper.cfbundle',
        includeInIndex=0, path=test_name+'.xctest', sourceTree='BUILT_PRODUCTS_DIR')
product_group = add('PBXGroup','products', name='Products', children=list(products.values()), sourceTree='<group>')
groups.append(product_group)
main_group = add('PBXGroup','main',children=groups,sourceTree='<group>')
package = add('XCLocalSwiftPackageReference','core',relativePath='.')


def configs(name, settings):
    ids = []
    for variant in ('Debug','Release'):
        flags = dict(settings)
        if name == 'Project':
            flags.update(SWIFT_OPTIMIZATION_LEVEL='-Onone' if variant == 'Debug' else '-O',
                         SWIFT_COMPILATION_MODE='incremental' if variant == 'Debug' else 'wholemodule',
                         ENABLE_TESTABILITY='YES' if variant == 'Debug' else 'NO',
                         DEBUG_INFORMATION_FORMAT='dwarf' if variant == 'Debug' else 'dwarf-with-dsym')
        else:
            flags['SWIFT_ACTIVE_COMPILATION_CONDITIONS'] = '$(inherited)' + (
                ' SESLE_APP' if name == 'Sesle' else '') + (' DEBUG' if variant == 'Debug' else '')
        ids.append(add('XCBuildConfiguration', name+variant, name=variant,
                       buildSettings=flags, baseConfigurationReference=config))
    return add('XCConfigurationList','list:'+name, buildConfigurations=ids,
               defaultConfigurationIsVisible=0, defaultConfigurationName='Release')


def phase(name, kind, refs):
    builds = []
    for item in refs:
        if item in (ref('package:'+name), ref('telemetry:'+name)):
            opts = dict(productRef=item)
        else:
            opts = dict(fileRef=item)
        if kind == 'CopyFiles':
            opts.update(settings={'ATTRIBUTES':['RemoveHeadersOnCopy']})
        builds.append(add('PBXBuildFile', name+kind+item, **opts))
    options = dict(dstPath='',dstSubfolderSpec=13,name='Embed App Extensions') if kind == 'CopyFiles' else {}
    return add('PBX'+kind+'BuildPhase',name+kind,buildActionMask=2147483647,files=builds,
               runOnlyForDeploymentPostprocessing=0,**options)


ids = []
for name, folder in zip(names, ['App','Keyboard','Live']):
    app = name == names[0]
    own = files[folder].copy()
    if folder != 'Live':
        own['VoiceBridge.swift'] = files['Shared']['Shared/VoiceBridge.swift']
    if folder != 'Keyboard':
        own['RecordingIntents.swift'] = files['Shared']['Shared/RecordingIntents.swift']
    if folder == 'Live':
        own['Localizable.strings'] = files['App']['Localizable.strings']
    frameworks = []
    if folder != 'Live':
        frameworks.append(add('XCSwiftPackageProductDependency','package:'+name,
                              package=package,productName='SesleCore'))
    if app:
        frameworks.append(add('XCSwiftPackageProductDependency','telemetry:'+name,
                              package=package,productName='SesleTelemetry'))
    phases = [phase(name,'Sources',[v for k,v in own.items() if k.endswith('.swift')]),
              phase(name,'Frameworks',frameworks),
              phase(name,'Resources',[v for k,v in own.items() if k.endswith(('.strings','.xcassets','.xcprivacy'))])]
    deps = []
    if app:
        for other in names[1:]:
            proxy = add('PBXContainerItemProxy','proxy:'+other,containerPortal=ref('project'),proxyType=1,
                        remoteGlobalIDString=ref('target:'+other),remoteInfo=other)
            deps.append(add('PBXTargetDependency','dep:'+other,target=ref('target:'+other),targetProxy=proxy))
        phases.append(phase(name,'CopyFiles',[products[n] for n in names[1:]]))
    settings = dict(PRODUCT_BUNDLE_IDENTIFIER='$(SESLE_BUNDLE_ID)' + ('' if app else '.' + folder.lower()),
                    INFOPLIST_FILE=folder+'/Info.plist', PRODUCT_NAME='$(TARGET_NAME)',
                    GENERATE_INFOPLIST_FILE='NO', APPLICATION_EXTENSION_API_ONLY='NO' if app else 'YES',
                    SKIP_INSTALL='NO' if app else 'YES',
                    LD_RUNPATH_SEARCH_PATHS='$(inherited) @executable_path/Frameworks' +
                    ('' if app else ' @executable_path/../../Frameworks'))
    if folder != 'Live':
        settings['CODE_SIGN_ENTITLEMENTS'] = f'{folder}/{folder}.entitlements'
    if app:
        settings['ASSETCATALOG_COMPILER_APPICON_NAME'] = 'AppIcon'
    ids.append(add('PBXNativeTarget','target:'+name,buildConfigurationList=configs(name,settings),
                   buildPhases=phases,buildRules=[],dependencies=deps,name=name,
                   packageProductDependencies=frameworks,productName=name,productReference=products[name],
                   productType='com.apple.product-type.'+('application' if app else 'app-extension')))

test_proxy = add('PBXContainerItemProxy','ui-proxy',containerPortal=ref('project'),
                 proxyType=1,remoteGlobalIDString=ids[0],remoteInfo=names[0])
host = add('PBXTargetDependency','ui-host',target=ids[0],targetProxy=test_proxy)
ui_settings = dict(PRODUCT_BUNDLE_IDENTIFIER='$(SESLE_BUNDLE_ID).uitests', PRODUCT_NAME='$(TARGET_NAME)',
                   GENERATE_INFOPLIST_FILE='YES', TEST_TARGET_NAME=names[0], SKIP_INSTALL='YES',
                   LD_RUNPATH_SEARCH_PATHS='$(inherited) @executable_path/Frameworks @loader_path/Frameworks')
ui_id = add('PBXNativeTarget','target:'+test_name,buildConfigurationList=configs(test_name,ui_settings),
            buildPhases=[phase(test_name,'Sources',list(files['UITests'].values())),
                         phase(test_name,'Frameworks',[]),phase(test_name,'Resources',[])],
            buildRules=[],dependencies=[host],name=test_name,productName=test_name,
            productReference=products[test_name], productType='com.apple.product-type.bundle.ui-testing')
ids.append(ui_id)

flags = dict(CLANG_ENABLE_MODULES='YES',CODE_SIGN_STYLE='Automatic',CURRENT_PROJECT_VERSION='7',
             IPHONEOS_DEPLOYMENT_TARGET='17.4',MARKETING_VERSION='0.6.0',SDKROOT='iphoneos',
             SUPPORTED_PLATFORMS='iphoneos iphonesimulator', SUPPORTS_MACCATALYST='NO',
             SWIFT_VERSION='5.0',TARGETED_DEVICE_FAMILY='1,2',SWIFT_EMIT_LOC_STRINGS='NO')
root = add('PBXProject','project',attributes=dict(BuildIndependentTargetsInParallel='YES',
    TargetAttributes={ui_id:dict(TestTargetID=ids[0])},LastUpgradeCheck='1620',LastSwiftUpdateCheck='1620'),buildConfigurationList=configs('Project', flags),
    compatibilityVersion='Xcode 14.0',developmentRegion='en',hasScannedForEncodings=0,
    knownRegions=languages+['Base'],mainGroup=main_group,packageReferences=[package],
    productRefGroup=product_group,projectDirPath='',projectRoot='',targets=ids)
obj = dict(archiveVersion=1,classes={},objectVersion=56,objects=objects,rootObject=root)
(project/'project.pbxproj').write_text('// !$*UTF8*$!\n'+syntax(obj)+'\n')
launch = f'<BuildableReference BuildableIdentifier="primary" BlueprintIdentifier="{ids[0]}" BuildableName="Sesle.app" BlueprintName="Sesle" ReferencedContainer="container:Sesle.xcodeproj"/>'
ui_ref = f'<BuildableReference BuildableIdentifier="primary" BlueprintIdentifier="{ui_id}" BuildableName="SesleUITests.xctest" BlueprintName="SesleUITests" ReferencedContainer="container:Sesle.xcodeproj"/>'
(schemes/'Sesle.xcscheme').write_text(f'''<?xml version="1.0" encoding="UTF-8"?>
<Scheme LastUpgradeVersion="1620" version="1.7">
 <BuildAction parallelizeBuildables="YES" buildImplicitDependencies="YES">
  <BuildActionEntries>
   <BuildActionEntry buildForTesting="YES" buildForRunning="YES" buildForProfiling="YES" buildForArchiving="YES" buildForAnalyzing="YES">
    {launch}
   </BuildActionEntry>
   <BuildActionEntry buildForTesting="YES" buildForRunning="NO" buildForProfiling="NO" buildForArchiving="NO" buildForAnalyzing="NO">
    {ui_ref}
   </BuildActionEntry>
  </BuildActionEntries>
 </BuildAction>
 <TestAction buildConfiguration="Debug" selectedDebuggerIdentifier="Xcode.DebuggerFoundation.Debugger.LLDB" selectedLauncherIdentifier="Xcode.DebuggerFoundation.Launcher.LLDB" shouldUseLaunchSchemeArgsEnv="YES">
  <Testables><TestableReference skipped="NO" parallelizable="NO">{ui_ref}</TestableReference></Testables>
 </TestAction>
 <LaunchAction buildConfiguration="Debug" selectedDebuggerIdentifier="Xcode.DebuggerFoundation.Debugger.LLDB" selectedLauncherIdentifier="Xcode.DebuggerFoundation.Launcher.LLDB" launchStyle="0" useCustomWorkingDirectory="NO" ignoresPersistentStateOnLaunch="NO" debugDocumentVersioning="YES" allowLocationSimulation="YES">
  <BuildableProductRunnable runnableDebuggingMode="0">{launch}</BuildableProductRunnable>
 </LaunchAction>
 <ProfileAction buildConfiguration="Release" shouldUseLaunchSchemeArgsEnv="YES"><BuildableProductRunnable runnableDebuggingMode="0">{launch}</BuildableProductRunnable></ProfileAction>
 <AnalyzeAction buildConfiguration="Debug"/>
 <ArchiveAction buildConfiguration="Release" revealArchiveInOrganizer="YES"/>
</Scheme>
''')
