import { test, expect } from '@playwright/test';
test.beforeEach(async({page})=>{
  await page.addInitScript(()=>localStorage.setItem('index-guide-seen','1'));
});
test('create, rate, save and restore a library',async({page})=>{
  await page.goto('/');
  await page.getByRole('button',{name:'+ Add'}).click();
  await page.getByLabel('Title',{exact:true}).fill('Test game');
  await page.getByRole('button',{name:'8',exact:true}).click();
  await page.getByRole('button',{name:'Save',exact:true}).click();
  await expect(page.getByText('Test game')).toBeVisible();
  await page.reload();
  await page.getByText('Test game').click();
  await expect(page.getByRole('button',{name:'8',exact:true})).toHaveClass(/on/);
  await page.getByRole('button',{name:'☆ Save'}).click();
  await expect(page.getByRole('button',{name:'★ Saved'})).toBeVisible();
  await page.getByRole('button',{name:'Close'}).click();
  await page.getByRole('button',{name:'Profile'}).click();
  const dl=page.waitForEvent('download');
  await page.getByRole('button',{name:'Export library'}).click();
  expect((await dl).suggestedFilename()).toBe('INDEX_IT.zip');
});
test('mobile layout and category switching',async({page})=>{
  await page.setViewportSize({width:390,height:740});
  await page.goto('/');
  await page.getByRole('button',{name:'Movies',exact:true}).click();
  await expect(page.locator('.hero h2')).toHaveText('Movies');
  await page.getByRole('button',{name:'Add entry'}).click();
  await expect(page.getByLabel('Category')).toHaveValue('MOVIE');
  expect(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth)).toBeTruthy();
});
test('restore exported ZIP after deleting an entry',async({page},testInfo)=>{
  await page.goto('/');
  await page.getByRole('button',{name:'+ Add'}).click();
  await page.getByLabel('Title',{exact:true}).fill('Archive test');
  await page.getByRole('button',{name:'Save',exact:true}).click();
  await page.getByRole('button',{name:'Profile'}).click();
  const download=page.waitForEvent('download');
  await page.getByRole('button',{name:'Export library'}).click();
  const file=await download, path=testInfo.outputPath('backup.zip');
  await file.saveAs(path);
  await page.getByRole('button',{name:'Close'}).click();
  await page.getByText('Archive test').click();
  page.once('dialog',d=>d.accept());
  await page.getByRole('button',{name:'Delete',exact:true}).click();
  await page.getByRole('button',{name:'Profile'}).click();
  page.once('dialog',d=>d.accept());
  await page.locator('#import').setInputFiles(path);
  await expect(page.getByText('Archive test')).toBeVisible();
});

