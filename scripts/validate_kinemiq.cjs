const {readFileSync} = require('node:fs');
const {validateBytes} = require('gltf-validator');

async function main() {
  for (const file of process.argv.slice(2)) {
    const {issues} = await validateBytes(readFileSync(file), {maxIssues: 0});
    console.log(file, issues.numErrors, 'errors,', issues.numWarnings, 'warnings');
    for (const message of issues.messages.filter(item => item.severity <= 1)) {
      console.log(message.code, message.pointer, message.message);
    }
    if (issues.numErrors) process.exitCode = 1;
  }
}
main().catch(error => { console.error(error); process.exitCode = 1; });
