import importlib.util
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch
import zipfile

spec = importlib.util.spec_from_file_location("central", Path(__file__).with_name("publish-central.py"))
central = importlib.util.module_from_spec(spec)
spec.loader.exec_module(central)


class CentralBundleTest(unittest.TestCase):
    def setUp(self):
        self.workspace = tempfile.TemporaryDirectory()
        self.addCleanup(self.workspace.cleanup)
        self.root = Path(self.workspace.name)
        for artifact in central.ARTIFACTS:
            folder = self.root / "com/lesofn/archforge" / artifact / "0.1.0"
            folder.mkdir(parents=True)
            (folder / f"{artifact}-0.1.0.pom").write_text(
                f'<project xmlns="http://maven.apache.org/POM/4.0.0"><groupId>{central.GROUP}</groupId>'
                f'<artifactId>{artifact}</artifactId><version>0.1.0</version><name>{artifact}</name>'
                '<description>Platform</description><url>https://github.com/sofn/ArchForge</url>'
                '<licenses><license><name>Apache-2.0</name><url>https://www.apache.org/licenses/LICENSE-2.0</url></license></licenses>'
                '<developers><developer><id>sofn</id><name>Maintainers</name></developer></developers>'
                '<scm><url>https://github.com/sofn/ArchForge</url><connection>scm:git:https://github.com/sofn/ArchForge.git</connection></scm></project>')
            if artifact != "archforge-dependencies":
                for suffix in ("", "-sources", "-javadoc"):
                    with zipfile.ZipFile(folder / f"{artifact}-0.1.0{suffix}.jar", "w") as archive:
                        archive.writestr("META-INF/MANIFEST.MF", "Manifest-Version: 1.0\n")

    def test_complete_set_is_packaged_with_checksums(self):
        output = self.root / "bundle.zip"
        report = central.bundle(self.root, "0.1.0", output)
        self.assertEqual(12, report["coordinates"])
        with zipfile.ZipFile(output) as archive:
            self.assertTrue(all(name + ".sha256" in archive.namelist() for name in archive.namelist() if name.endswith(".pom")))

    def test_missing_sources_jar_is_rejected(self):
        next(self.root.rglob("*-sources.jar")).unlink()
        with self.assertRaisesRegex(ValueError, "Missing release artifact"):
            central.bundle(self.root, "0.1.0", self.root / "bundle.zip")

    def test_snapshot_is_rejected(self):
        with self.assertRaisesRegex(ValueError, "non-SNAPSHOT"):
            central.release_files(self.root, "0.1.0-SNAPSHOT")

    def test_missing_metadata_is_rejected(self):
        pom = next(self.root.rglob("*.pom"))
        pom.write_text(pom.read_text().replace("<name>Maintainers</name>", ""))
        with self.assertRaisesRegex(ValueError, "developers/developer/name"):
            central.release_files(self.root, "0.1.0")

    def test_unpublished_internal_dependency_is_rejected(self):
        pom = next(self.root.rglob("*.pom"))
        pom.write_text(pom.read_text().replace("</project>",
            '<dependencies><dependency><groupId>com.lesofn.archforge</groupId>'
            '<artifactId>archforge-meta-designer</artifactId><version>0.1.0</version>'
            '</dependency></dependencies></project>'))
        with self.assertRaisesRegex(ValueError, "unpublished platform dependency"):
            central.release_files(self.root, "0.1.0")

    def test_signatures_are_required_for_publication(self):
        with self.assertRaisesRegex(ValueError, "Missing release signature"):
            central.bundle(self.root, "0.1.0", self.root / "bundle.zip", True)

    def test_missing_credentials_never_send_network_request(self):
        with patch.dict("os.environ", {}, clear=True), patch.object(central.urllib.request, "urlopen") as request:
            with self.assertRaisesRegex(ValueError, "CENTRAL_USERNAME"):
                central.upload(self.root / "bundle.zip")
            request.assert_not_called()


if __name__ == "__main__":
    unittest.main()
